/**
 * 服务端标准明细同步：切项目（或登录后首次确定项目）时拉
 * `GET /standard/detail/{projectId}`，把服务端下发的重绘几何、形状样式、熔丝色
 * 落进当前项目样式 —— 服务端下发的键覆盖本地同名键，未下发的键保持本地不动。
 *
 * 几何按「套用时 token 化」的同一口径处理：把实测样式值（填充/描边/线宽/圆角/
 * 文字色/字号/字重）回填到该形状配置，几何里对应属性换成 `{{fill}}` 等占位，
 * 这样样式面板字段与重绘结果一一对应、改面板能即时换肤。该形状被本地改过
 * （面板值偏离默认）时只换几何、不回填，避免每次拉取都覆盖用户的调整。
 *
 * 拉取失败只打印告警并退回本地样式（离线/未登录/接口未就绪都照常可用）。
 */
import { watch } from 'vue'
import { message } from 'ant-design-vue'
import { getStandardDetail, saveFuseColor, saveShapeStyle } from '@/api/standardController'
import { parseSymbolGeometry } from '@/components/nodes/symbolElement'
import { editableSymbolOfShape, tokenizeGeometryToTheme } from '@/components/nodes/symbolRegistry'
import { useNodeTheme, WIRE_STYLE_KEY } from '@/stores/nodeTheme'
import type { ShapeTokens } from '@/stores/nodeTheme'
import { useProjectStore } from '@/stores/project'
import { toLongParam } from '@/utils/json'

/** 把服务端标准明细绑到「当前项目」：main.ts 在 pinia 安装后调用一次 */
export function bindStandardSync() {
  const projectStore = useProjectStore()
  watch(
    () => projectStore.currentProjectId,
    (id) => void syncProjectStandard(id),
    { immediate: true },
  )
}

/** 立即按当前项目重拉一次（AI 生成后调用：生成即落库，重拉即应用） */
export function refreshProjectStandard(): Promise<void> {
  return syncProjectStandard(useProjectStore().currentProjectId)
}

/** tokens 兼容形态：后端按 JSON 字符串入库，网关透传时也可能仍是字符串 */
function normalizeTokens(raw: unknown): ShapeTokens | null {
  if (raw == null) return null
  if (typeof raw === 'string') {
    try {
      const parsed = JSON.parse(raw)
      return parsed && typeof parsed === 'object' && !Array.isArray(parsed)
        ? (parsed as ShapeTokens)
        : null
    } catch {
      return null
    }
  }
  if (typeof raw === 'object' && !Array.isArray(raw)) return raw as ShapeTokens
  return null
}

const shapeStyleSaves = new Map<string, Promise<void>>()

/** 立即把某形状当前的样式差集保存到服务端（空差集 = 服务端覆盖为「与默认一致」） */
export function saveShapeStyleNow(shapeKey: string): Promise<void> {
  const projectId = toLongParam(useProjectStore().currentProjectId)
  if (projectId == null) return Promise.resolve()
  const theme = useNodeTheme()
  // 连线：后端校验外径/内径必须成对给（差集只有一项、或恢复默认时的空对象都会被拒），所以提交完整生效值
  const tokens =
    shapeKey === WIRE_STYLE_KEY ? theme.tokensOf(shapeKey) : theme.shapeStyleDiff(shapeKey)
  const task = (async () => {
    try {
      await saveShapeStyle(
        { projectId: projectId as number } as API.saveShapeStyleParams,
        { shapeKey, tokens } as API.StandardShapeStyleSaveRequest,
      )
    } catch (err) {
      console.warn('[standard] 保存形状样式失败（本地已生效）', err)
      message.warning('形状样式已本地生效，但保存到服务端失败')
    }
  })()
  shapeStyleSaves.set(shapeKey, task)
  return task
}

/** 等该形状最近一次样式保存落地（恢复默认前调用，避免保存晚于重置把服务端行又写回来） */
export async function awaitPendingShapeStyleSave(shapeKey: string): Promise<void> {
  await shapeStyleSaves.get(shapeKey)?.catch(() => undefined)
}

const fuseColorSaves = new Map<string, Promise<void>>()

/**
 * 立即保存某熔丝形状的颜色；不传颜色则取当前生效值（本地覆盖 → 登记默认色）。
 */
export async function saveFuseColorNow(fuseKey: string, color?: string): Promise<void> {
  const projectId = toLongParam(useProjectStore().currentProjectId)
  if (projectId == null) return
  const theme = useNodeTheme()
  const task = (async () => {
    try {
      await saveFuseColor(
        { projectId: projectId as number } as API.saveFuseColorParams,
        {
          fuseKey,
          color: color ?? theme.fuseOverrides()[fuseKey] ?? theme.fuseDefaultColor(fuseKey),
        } as API.StandardFuseColorSaveRequest,
      )
    } catch (err) {
      console.warn('[standard] 保存熔丝色失败（本地已生效）', err)
      message.warning('熔丝色已本地生效，但保存到服务端失败')
    }
  })()
  fuseColorSaves.set(fuseKey, task)
  await task
}

/** 等该熔丝形状最近一次颜色保存落地（恢复前调用，避免保存晚于重置把服务端行又写回来） */
export async function awaitPendingFuseColorSave(fuseKey: string): Promise<void> {
  await fuseColorSaves.get(fuseKey)?.catch(() => undefined)
}

async function syncProjectStandard(projectId: string | number | null | undefined) {
  const pid = toLongParam(projectId)
  if (pid == null) return
  try {
    const resp = await getStandardDetail({ projectId: pid as number })
    applyStandardDetail(resp.data)
  } catch (err) {
    console.warn('[standard] 拉取服务端标准明细失败，暂用本地样式', err)
  }
}

/**
 * 把一份几何套用到某符号（服务端下发与本地直转共用同一口径）：
 * 白名单不过检就原样返回 false（保留本地/内置），过检则按
 * 「套用时 token 化」把实测样式值回填到该形状配置，几何里换成 {{占位}}。
 *
 * @returns 是否套用成功
 */
export function applyGeometryLocally(symbolKey: string, raw: unknown): boolean {
  const key = String(symbolKey ?? '')
  if (!key) return false
  // 与节点 data.symbol 同一白名单；不过检时打印原因并跳过该项（保留本地/内置）
  const geometry = parseSymbolGeometry(raw)
  if (!geometry) return false
  const theme = useNodeTheme()
  const target = editableSymbolOfShape(key)
  const themeKey = target?.varThemeKey
  const tokenized = target ? tokenizeGeometryToTheme(geometry, target) : null
  if (!tokenized || !themeKey) {
    theme.setSymbol(key, geometry)
    return true
  }
  theme.setSymbol(key, tokenized.geometry)
  if (!theme.isShapeDirty(themeKey)) theme.setTokens(themeKey, tokenized.tokens)
  return true
}

function applyStandardDetail(detail: API.StandardVO | null | undefined) {
  const theme = useNodeTheme()

  const serverKeys = new Set<string>()
  for (const row of detail?.symbols ?? []) {
    const key = row?.symbolKey ? String(row.symbolKey) : ''
    if (!key) continue
    serverKeys.add(key)
    applyGeometryLocally(key, row.geometry)
  }
  theme.setServerSymbolKeys(serverKeys)

  for (const row of detail?.shapeStyles ?? []) {
    const key = row?.shapeKey ? String(row.shapeKey) : ''
    const patch = normalizeTokens(row?.tokens)
    if (key && patch) theme.setTokens(key, patch)
  }
  for (const row of detail?.fuseColors ?? []) {
    const key = row?.fuseKey ? String(row.fuseKey) : ''
    if (key && row?.color) theme.setFuseColor(key, String(row.color))
  }
}
