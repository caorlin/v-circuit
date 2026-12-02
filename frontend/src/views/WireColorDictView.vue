<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch } from 'vue'
import {
  Alert,
  Badge,
  Button,
  Card,
  Form,
  FormItem,
  Input,
  Modal,
  Popconfirm,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
  message,
} from 'ant-design-vue'
import type { DefaultOptionType } from 'ant-design-vue/es/select'
import {
  addAlias,
  addBase,
  deleteAlias,
  disableBase,
  listAlias,
  listBase,
  refresh,
  reparse,
  unmapped as fetchUnmapped,
  updateBase,
} from '@/api/dictWireColorController'
import { getVehicleModelOption } from '@/api/vehicleModelController'
import { useProjectStore } from '@/stores/project'
import { toLongParam } from '@/utils/json'

/**
 * 线色配置页（项目设置 → 线色配置）：基色 / 别名 / 未识别线色 + 解析器操作。
 *
 * <p>解析闭环是「改字典 → refresh（刷新解析器内存） → reparse（幂等重扫未识别记录）」，
 * 页面在补映射/增删别名后自动串完；页头的「刷新缓存 / 重解析」给「字典被外部改动」
 * 「删了别名」等场景留手动入口。
 *
 * <p>基色没有删除接口，停用（enabled=0）即下线：下拉只列启用基色，基色卡用「显示已停用」
 * 开关才能看到并重新启用；停用前若有别名指向它会先弹确认。
 *
 * <p>展示按「颜色优先」组织：基色渲染为大色块卡片网格；别名按基色分组（组头带色块，
 * 别名显示为可点击删除的标签）；未识别无待办时收起为一条成功提示。选色下拉的选项均带色块。
 *
 * <p>字典按车型隔离：顶部可选「通用模板（0）」或具体车型，页面展示的是「车型行 + 通用模板」
 * 合并后的生效视图；继承来的行只读，要改就在本车型下覆盖（新增一条同色码的车型行）。
 *
 * @author zyj
 * @date 2026/9/16
 */
const loading = ref(false)
const baseColors = ref<API.DictWireColor[]>([])
const aliases = ref<API.DictWireColorAlias[]>([])
const unmapped = ref<Array<{ raw: string; count: number }>>([])
/** 每个未识别原值当前选中的目标基色 */
const picked = ref<Record<string, string | undefined>>({})
const submitting = ref<Record<string, boolean>>({})
/** 别名列表的基色过滤（走 listAlias 的 colorCode 参数） */
const aliasFilter = ref<string | undefined>(undefined)
/** 基色卡是否显示已停用项 */
const showDisabledBase = ref(false)
/** 解析器操作结果（便于确认「补了别名但图没变」的问题） */
const lastReparse = ref<{ count: number; at: string } | null>(null)

const projectStore = useProjectStore()
/**
 * 当前编辑的车型：0 = 通用模板，其余为具体车型；字典按车型生效。
 * 车型 id 是雪花值，后端 Long 统一序列化成字符串，这里不能转 number，否则丢精度查不到行。
 */
const selectedModelId = ref<number | string>(0)
const vehicleModels = ref<API.VehicleModelVO[]>([])
const vehicleModelLoading = ref(false)

/**
 * 车型下拉：首项固定通用模板，未选项目时只剩模板。
 * id 运行时是雪花字符串，这里断言只为满足 Select 的 value 类型，不要拿去参与算术。
 */
const modelOptions = computed(() => [
  { value: 0, label: '通用模板（所有车型继承）' },
  ...vehicleModels.value
    .filter((m) => m.id !== undefined && m.id !== null)
    .map((m) => ({ value: m.id as number, label: m.modelName ?? `车型${m.id}` })),
])

/** 零值车型判断：vehicleModelId 回来是字符串 "0"，直接 === 0 永远不成立 */
function isTemplateModel(id?: number | string | null): boolean {
  return Number(id ?? 0) === 0
}

/** 是否为「继承通用模板」的行：本车型没有显式配置，只读 */
function isInherited(row: { vehicleModelId?: number | string }): boolean {
  return !isTemplateModel(selectedModelId.value) && isTemplateModel(row.vehicleModelId)
}

async function loadVehicleModels() {
  const pid = projectStore.currentProjectId
  if (pid == null) {
    vehicleModels.value = []
    return
  }
  vehicleModelLoading.value = true
  try {
    // getVehicleModelOption 返回 data 直接为 VehicleModelVO[]（无 records 包装）
    const res = await getVehicleModelOption({ projectId: toLongParam(pid) as number })
    vehicleModels.value = res?.data ?? []
  } catch {
    vehicleModels.value = []
  } finally {
    vehicleModelLoading.value = false
  }
}

/** 错误提示文案：Error 取 message，其余只给操作名 */
function errText(error: unknown, action: string): string {
  return error instanceof Error ? `${action}：${error.message}` : action
}

/* ------------------------------ 加载 ------------------------------ */

async function loadUnmapped() {
  const u = await fetchUnmapped({ vehicleModelId: selectedModelId.value })
  const map: Record<string, number> = u?.data ?? {}
  unmapped.value = Object.entries(map).map(([raw, count]) => ({ raw, count: Number(count) }))
}

/** 基色一次性拉全量（含已停用），卡片按开关本地过滤，避免频繁请求 */
async function loadBases() {
  const b = await listBase({ enabledOnly: false, vehicleModelId: selectedModelId.value })
  baseColors.value = b?.data ?? []
}

async function loadAliases() {
  const a = await listAlias({
    ...(aliasFilter.value ? { colorCode: aliasFilter.value } : {}),
    vehicleModelId: selectedModelId.value,
  })
  aliases.value = a?.data ?? []
}

async function loadAll() {
  loading.value = true
  try {
    await Promise.all([loadBases(), loadAliases(), loadUnmapped()])
  } catch (error) {
    message.error(errText(error, '线色配置加载失败'))
  } finally {
    loading.value = false
  }
}

/** 切换车型：先清空再重载，避免上一个车型的数据残留在表格里 */
async function onModelChange() {
  baseColors.value = []
  aliases.value = []
  unmapped.value = []
  picked.value = {}
  lastReparse.value = null
  await loadAll()
}

onMounted(async () => {
  await Promise.all([loadVehicleModels(), loadAll()])
})

/** 顶部项目切换后车型列表会变，回到通用模板并重载 */
watch(
  () => projectStore.currentProjectId,
  async (id, prev) => {
    if (String(id ?? '') === String(prev ?? '')) return
    selectedModelId.value = 0
    await Promise.all([loadVehicleModels(), loadAll()])
  },
)

/** 改写字典后统一刷新解析器并重扫（幂等），返回重解析条数 */
async function refreshAndReparse(): Promise<number> {
  await refresh()
  const r = await reparse({ vehicleModelId: selectedModelId.value })
  const count = Number(r?.data ?? 0)
  lastReparse.value = { count, at: new Date().toLocaleTimeString() }
  return count
}

/* ------------------------------ 选色下拉 ------------------------------ */

/** 下拉选项标签：色块 + 名称（色码），选中态与下拉里都带色块 */
function renderOptionLabel(c: API.DictWireColor) {
  const children = [
    h('span', {
      style: {
        width: '12px',
        height: '12px',
        borderRadius: '3px',
        border: '1px solid #d9d9d9',
        background: c.cssHex || '#333333',
        flex: '0 0 auto',
        display: 'inline-block',
      },
    }),
    h('span', null, `${c.nameZh ?? c.colorCode} (${c.colorCode})`),
  ]
  if (c.enabled !== 1) {
    children.push(h('span', { style: { color: '#8b99b0', fontSize: '12px' } }, ' 已停用'))
  }
  return h('span', { style: 'display:inline-flex;align-items:center;gap:6px' }, children)
}

function makeBaseOptions(includeDisabled: boolean) {
  return baseColors.value
    .filter((c) => !!c.colorCode && (includeDisabled || c.enabled === 1))
    .map((c) => ({
      value: c.colorCode as string,
      label: renderOptionLabel(c),
      searchText: `${c.colorCode ?? ''} ${c.nameZh ?? ''}`.toLowerCase(),
    }))
}

const enabledBaseOptions = computed(() => makeBaseOptions(false))

/** 别名过滤用：含已停用基色（要能查出指向停用基色的别名），标注状态 */
const allBaseOptions = computed(() => makeBaseOptions(true))

/** 按色码 / 中文名过滤（searchText 为 makeBaseOptions 附加的检索字段） */
function filterOption(input: string, option?: DefaultOptionType): boolean {
  const s = (input ?? '').trim().toLowerCase()
  if (!s) return true
  return String((option as { searchText?: string } | undefined)?.searchText ?? '').includes(s)
}

/* ------------------------------ 未识别线色 ------------------------------ */

/** 未识别总出现次数（条目数用 unmapped.length） */
const unmappedTotal = computed(() => unmapped.value.reduce((sum, u) => sum + u.count, 0))

/** 补别名 → 刷新解析器 → 重解析，一次点击走完闭环 */
async function mapTo(raw: string) {
  const colorCode = picked.value[raw]
  if (!colorCode) {
    message.warning('请先选择要映射到的颜色')
    return
  }
  submitting.value = { ...submitting.value, [raw]: true }
  try {
    const res = await addAlias({ alias: raw, colorCode, vehicleModelId: selectedModelId.value })
    if (res?.data === false) {
      message.warning('补映射失败：该车型下已存在同名别名')
      return
    }
    const count = await refreshAndReparse()
    message.success(`已补映射：${raw} → ${colorCode}，重解析 ${count} 条`)
    await Promise.all([loadAliases(), loadUnmapped()])
  } catch (error) {
    message.error(errText(error, '补映射失败'))
  } finally {
    submitting.value = { ...submitting.value, [raw]: false }
  }
}

/* ------------------------------ 基色管理 ------------------------------ */

const visibleBases = computed(() =>
  showDisabledBase.value ? baseColors.value : baseColors.value.filter((c) => c.enabled === 1),
)

const baseModalOpen = ref(false)
/** 编辑中的基色原行（含 sortNo/enabled 等表单外字段，保存时整行回传，避免被置空） */
const editingBaseRow = ref<API.DictWireColor | null>(null)
const baseForm = reactive({ colorCode: '', nameZh: '', cssHex: '#000000', remark: '' })
const baseSaving = ref(false)

function openAddBase() {
  editingBaseRow.value = null
  Object.assign(baseForm, { colorCode: '', nameZh: '', cssHex: '#000000', remark: '' })
  baseModalOpen.value = true
}

/** 在本车型下覆盖继承来的基色：预填模板值，保存时落成一条车型行 */
function openOverrideBase(row: API.DictWireColor) {
  editingBaseRow.value = null
  Object.assign(baseForm, {
    colorCode: row.colorCode ?? '',
    nameZh: row.nameZh ?? '',
    cssHex: row.cssHex ?? '#000000',
    remark: row.remark ?? '',
  })
  baseModalOpen.value = true
}

function openEditBase(row: API.DictWireColor) {
  editingBaseRow.value = row
  Object.assign(baseForm, {
    colorCode: row.colorCode ?? '',
    nameZh: row.nameZh ?? '',
    cssHex: row.cssHex ?? '#000000',
    remark: row.remark ?? '',
  })
  baseModalOpen.value = true
}

async function saveBase() {
  if (!baseForm.colorCode.trim()) {
    message.warning('请填写色码')
    return
  }
  if (!/^#[0-9a-fA-F]{6}$/.test(baseForm.cssHex.trim())) {
    message.warning('色值须为 #rrggbb')
    return
  }
  baseSaving.value = true
  try {
    const body: API.DictWireColor = {
      colorCode: baseForm.colorCode.trim(),
      nameZh: baseForm.nameZh.trim(),
      cssHex: baseForm.cssHex.trim(),
      remark: baseForm.remark.trim(),
      vehicleModelId: selectedModelId.value,
    }
    if (editingBaseRow.value) {
      // 只回传可编辑字段：所属车型由后端按 id 定位，带上视图车型会被当成迁移请求
      const res = await updateBase({
        id: editingBaseRow.value.id,
        colorCode: body.colorCode,
        nameZh: body.nameZh,
        cssHex: body.cssHex,
        remark: body.remark,
      })
      if (res?.data === false) {
        message.warning('保存失败：色码冲突或记录已变更，请刷新后重试')
        return
      }
    } else {
      const res = await addBase({ ...body, enabled: 1 })
      if (res?.data === false) {
        message.warning('新增失败：该车型下色码已存在')
        return
      }
    }
    await refresh()
    message.success(editingBaseRow.value ? '基色已更新' : '基色已新增')
    baseModalOpen.value = false
    await loadBases()
  } catch (error) {
    message.error(errText(error, '保存基色失败'))
  } finally {
    baseSaving.value = false
  }
}

/** 停用：先查有多少别名指向它，有引用则弹确认（停用后这些别名仍指向该色码） */
async function disableBaseRow(row: API.DictWireColor) {
  if (!row.id) return
  if (isInherited(row)) {
    message.warning('该基色继承自通用模板，请先在本车型下覆盖再调整')
    return
  }
  let refCount = 0
  try {
    const a = await listAlias({
      colorCode: row.colorCode,
      vehicleModelId: selectedModelId.value,
    })
    refCount = a?.data?.length ?? 0
  } catch {
    // 查不到引用数不阻断停用，按 0 处理
  }
  const doDisable = async () => {
    try {
      await disableBase({ id: row.id as number })
      await refresh()
      message.success(`已停用 ${row.colorCode}`)
      await loadBases()
    } catch (error) {
      message.error(errText(error, '停用失败'))
    }
  }
  if (!refCount) {
    await doDisable()
    return
  }
  Modal.confirm({
    title: `停用基色 ${row.colorCode}？`,
    content: `仍有 ${refCount} 条别名指向该基色：停用后它不再出现在可选列表，但这些别名仍按该色码解析。`,
    okText: '停用',
    okType: 'danger',
    cancelText: '取消',
    onOk: doDisable,
  })
}

async function enableBaseRow(row: API.DictWireColor) {
  if (isInherited(row)) {
    message.warning('该基色继承自通用模板，无需在本车型启用')
    return
  }
  try {
    await updateBase({ id: row.id, enabled: 1 })
    await refresh()
    message.success(`已启用 ${row.colorCode}`)
    await loadBases()
  } catch (error) {
    message.error(errText(error, '启用失败'))
  }
}

/* ------------------------------ 别名管理 ------------------------------ */

/** 别名按基色分组：组头带色块与颜色名，指向已停用基色的组排最后并标注 */
const aliasGroups = computed(() => {
  const order = new Map(baseColors.value.map((c, i) => [c.colorCode ?? '', i]))
  const groups = new Map<
    string,
    {
      code: string
      nameZh?: string
      cssHex?: string
      enabled: boolean
      items: API.DictWireColorAlias[]
    }
  >()
  for (const a of aliases.value) {
    const code = a.colorCode ?? ''
    let g = groups.get(code)
    if (!g) {
      const base = baseColors.value.find((c) => c.colorCode === code)
      g = {
        code,
        nameZh: base?.nameZh,
        cssHex: base?.cssHex,
        enabled: base?.enabled !== 0,
        items: [],
      }
      groups.set(code, g)
    }
    g.items.push(a)
  }
  return [...groups.values()].sort(
    (x, y) =>
      Number(x.enabled) - Number(y.enabled) ||
      (order.get(x.code) ?? 999) - (order.get(y.code) ?? 999) ||
      x.code.localeCompare(y.code),
  )
})

const aliasModalOpen = ref(false)
const aliasForm = reactive<{ alias: string; colorCode: string | undefined }>({
  alias: '',
  colorCode: undefined,
})
const aliasSaving = ref(false)

function openAddAlias(colorCode?: string) {
  aliasForm.alias = ''
  aliasForm.colorCode = colorCode
  aliasModalOpen.value = true
}

async function saveAlias() {
  const alias = aliasForm.alias.trim()
  if (!alias) {
    message.warning('请填写别名原值')
    return
  }
  if (!aliasForm.colorCode) {
    message.warning('请选择指向的基色')
    return
  }
  aliasSaving.value = true
  try {
    const res = await addAlias({
      alias,
      colorCode: aliasForm.colorCode,
      vehicleModelId: selectedModelId.value,
    })
    if (res?.data === false) {
      message.warning('新增失败：该车型下已存在同名别名')
      return
    }
    const count = await refreshAndReparse()
    message.success(`已新增别名，重解析 ${count} 条`)
    aliasModalOpen.value = false
    await Promise.all([loadAliases(), loadUnmapped()])
  } catch (error) {
    message.error(errText(error, '新增别名失败'))
  } finally {
    aliasSaving.value = false
  }
}

/** 删除别名后同样重解析：该别名命中的记录会重新进入未识别列表 */
async function removeAlias(row: API.DictWireColorAlias) {
  if (!row.id) return
  if (isInherited(row)) {
    message.warning('该别名继承自通用模板，不能在本车型删除')
    return
  }
  try {
    await deleteAlias({ id: row.id })
    const count = await refreshAndReparse()
    message.success(`已删除别名，重解析 ${count} 条`)
    await Promise.all([loadAliases(), loadUnmapped()])
  } catch (error) {
    message.error(errText(error, '删除失败'))
  }
}

/* ------------------------------ 解析器操作 ------------------------------ */

async function doRefresh() {
  try {
    await refresh()
    message.success('已刷新解析器缓存')
  } catch (error) {
    message.error(errText(error, '刷新失败'))
  }
}

async function doReparse() {
  try {
    const count = await refreshAndReparse()
    message.success(`重解析完成，已处理 ${count} 条`)
    await loadUnmapped()
  } catch (error) {
    message.error(errText(error, '重解析失败'))
  }
}

/* ------------------------------ 表格列 ------------------------------ */

const unmappedColumns = [
  { title: '未识别原值', dataIndex: 'raw', key: 'raw' },
  { title: '出现次数', dataIndex: 'count', key: 'count', width: 100 },
  { title: '映射为', key: 'map', width: 340 },
]
</script>

<template>
  <div class="wire-color-page">
    <div class="wire-color-page__toolbar">
      <div class="wire-color-page__toolbar-main">
        <h2 class="wire-color-page__title">线色配置</h2>
        <p class="wire-color-page__subtitle">
          维护图纸线色的解析字典：未配置的色码与别名继承通用模板，车型行覆盖模板；补上映射后自动重解析。
        </p>
      </div>
      <div class="wire-color-page__toolbar-actions">
        <Space>
          <span class="wire-color-page__hint">车型</span>
          <Select
            v-model:value="selectedModelId"
            :options="modelOptions"
            :loading="vehicleModelLoading"
            style="width: 220px"
            show-search
            option-filter-prop="label"
            @change="onModelChange"
          />
        </Space>
        <Space>
          <Tooltip title="字典被外部改动（直接改库、脚本导入）后，先刷新解析器内存缓存">
            <Button @click="doRefresh">刷新缓存</Button>
          </Tooltip>
          <Button @click="doReparse">重解析未识别</Button>
        </Space>
        <span v-if="lastReparse" class="wire-color-page__hint">
          上次重解析 {{ lastReparse.count }} 条 · {{ lastReparse.at }}
        </span>
      </div>
    </div>

    <!-- 未识别：有待办才展开卡片，无待办收起为一条成功提示 -->
    <Card
      v-if="loading || unmapped.length"
      :loading="loading"
      class="wire-color-page__card wire-color-page__card--alert"
    >
      <template #title>
        <Badge :count="unmapped.length" :offset="[10, -2]">未识别线色</Badge>
      </template>
      <template #extra>
        <span v-if="unmappedTotal" class="wire-color-page__hint">
          共 {{ unmappedTotal }} 处 · 按出现次数降序
        </span>
      </template>
      <Table
        :columns="unmappedColumns"
        :data-source="[...unmapped].sort((a, b) => b.count - a.count)"
        :locale="{ emptyText: '当前没有未识别的线色' }"
        :pagination="false"
        row-key="raw"
        size="middle"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'raw'">
            <span class="wire-color-page__raw vc-mono">{{ record.raw }}</span>
          </template>
          <template v-else-if="column.key === 'count'">
            <span class="wire-color-page__count">{{ record.count }}</span>
          </template>
          <template v-else-if="column.key === 'map'">
            <Space>
              <Select
                v-model:value="picked[record.raw]"
                :options="enabledBaseOptions"
                :filter-option="filterOption"
                placeholder="选择颜色"
                style="width: 200px"
                show-search
              />
              <Button type="primary" :loading="submitting[record.raw]" @click="mapTo(record.raw)">
                补映射
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>
    <Alert
      v-else
      type="success"
      show-icon
      message="所有线色均已识别"
      description="图纸里没有落在字典外的线色写法。新导入图纸产生未识别写法时，会在这里列出并可直接补映射。"
      class="wire-color-page__card"
    />

    <!-- 基色：色卡网格 -->
    <Card :loading="loading" class="wire-color-page__card">
      <template #title>
        <Space :size="8">
          基色
          <span class="wire-color-page__count-hint">{{ visibleBases.length }} 种</span>
        </Space>
      </template>
      <template #extra>
        <Space>
          <span class="wire-color-page__hint">
            <Switch v-model:checked="showDisabledBase" size="small" /> 显示已停用
          </span>
          <Button type="primary" @click="openAddBase">新增基色</Button>
        </Space>
      </template>
      <div v-if="visibleBases.length" class="wire-color-page__base-grid">
        <div
          v-for="c in visibleBases"
          :key="c.id"
          class="wire-color-page__base-card"
          :class="{ 'wire-color-page__base-card--disabled': c.enabled !== 1 }"
        >
          <div class="wire-color-page__base-swatch" :style="{ background: c.cssHex || '#333333' }">
            <span v-if="c.enabled !== 1" class="wire-color-page__base-flag">已停用</span>
          </div>
          <div class="wire-color-page__base-body">
            <div class="wire-color-page__base-name">
              <span class="wire-color-page__base-name-zh">{{ c.nameZh || '未命名' }}</span>
              <span class="wire-color-page__base-code vc-mono">{{ c.colorCode }}</span>
              <Tag v-if="isInherited(c)" color="default" class="wire-color-page__base-inherit">
                继承
              </Tag>
            </div>
            <div class="wire-color-page__base-hex vc-mono">{{ c.cssHex }}</div>
            <div class="wire-color-page__base-actions">
              <template v-if="isInherited(c)">
                <Button type="link" size="small" @click="openOverrideBase(c)">在本车型覆盖</Button>
              </template>
              <template v-else>
                <Button type="link" size="small" @click="openEditBase(c)">编辑</Button>
                <Button
                  v-if="c.enabled === 1"
                  type="link"
                  size="small"
                  danger
                  @click="disableBaseRow(c)"
                >
                  停用
                </Button>
                <Button v-else type="link" size="small" @click="enableBaseRow(c)">启用</Button>
              </template>
            </div>
          </div>
        </div>
      </div>
      <div v-else class="wire-color-page__empty">
        {{ showDisabledBase ? '暂无基色' : '暂无启用的基色，打开「显示已停用」可查看已停用项' }}
      </div>
    </Card>

    <!-- 别名：按基色分组 -->
    <Card :loading="loading" class="wire-color-page__card">
      <template #title>
        <Space :size="8">
          别名
          <span class="wire-color-page__count-hint">{{ aliases.length }} 条</span>
        </Space>
      </template>
      <template #extra>
        <Space>
          <Select
            v-model:value="aliasFilter"
            :options="allBaseOptions"
            :filter-option="filterOption"
            placeholder="按基色过滤"
            style="width: 200px"
            allow-clear
            show-search
            @change="loadAliases"
          />
          <Button type="primary" @click="openAddAlias()">新增别名</Button>
        </Space>
      </template>
      <div v-if="aliasGroups.length" class="wire-color-page__alias-groups">
        <div v-for="g in aliasGroups" :key="g.code" class="wire-color-page__alias-group">
          <div class="wire-color-page__alias-head">
            <span
              class="wire-color-page__alias-dot"
              :style="{ background: g.cssHex || '#333333' }"
            />
            <span class="wire-color-page__alias-name">{{ g.nameZh ?? '未知基色' }}</span>
            <span class="wire-color-page__alias-code vc-mono">{{ g.code }}</span>
            <Tag v-if="!g.enabled" color="default" class="wire-color-page__alias-flag">
              基色已停用
            </Tag>
            <span class="wire-color-page__alias-count">{{ g.items.length }} 条别名</span>
            <Button
              type="link"
              size="small"
              class="wire-color-page__alias-add"
              @click="openAddAlias(g.code)"
            >
              + 补一条
            </Button>
          </div>
          <div class="wire-color-page__alias-tags">
            <Popconfirm
              v-for="a in g.items"
              :key="a.id"
              :disabled="isInherited(a)"
              :title="
                isInherited(a)
                  ? '该别名继承自通用模板，不能在本车型删除'
                  : '删除该别名？删除后会重解析，命中的记录将回到未识别列表。'
              "
              ok-text="删除"
              cancel-text="取消"
              @confirm="removeAlias(a)"
            >
              <Tag
                :color="isInherited(a) ? 'default' : a.source === 'system' ? 'blue' : 'green'"
                class="wire-color-page__alias-tag"
                :title="
                  isInherited(a)
                    ? '继承自通用模板'
                    : `${a.source === 'system' ? '预置' : '人工'} · 点击删除`
                "
              >
                {{ a.alias }}
              </Tag>
            </Popconfirm>
          </div>
        </div>
      </div>
      <div v-else class="wire-color-page__empty">
        {{ aliasFilter ? '该基色下暂无别名' : '暂无别名' }}
      </div>
      <div class="wire-color-page__legend">
        <Tag color="blue">预置</Tag>
        <Tag color="green">人工</Tag>
        <span>点击别名标签可删除；删除或新增后自动重解析。</span>
      </div>
      <div class="wire-color-page__legend">
        <Tag color="default">继承</Tag>
        <span>未在本车型配置的色码与别名继承通用模板；要调整请先「在本车型覆盖」。</span>
      </div>
    </Card>

    <!-- 基色新增/编辑 -->
    <Modal
      :open="baseModalOpen"
      :title="
        editingBaseRow
          ? '编辑基色'
          : isTemplateModel(selectedModelId)
            ? '新增基色（通用模板）'
            : '新增车型基色（覆盖通用模板）'
      "
      :confirm-loading="baseSaving"
      ok-text="保存"
      cancel-text="取消"
      @ok="saveBase"
      @cancel="baseModalOpen = false"
    >
      <Form layout="vertical">
        <FormItem label="色码" required>
          <Input v-model:value="baseForm.colorCode" placeholder="如 R / BR / GY" :maxlength="16" />
        </FormItem>
        <FormItem label="中文名">
          <Input v-model:value="baseForm.nameZh" placeholder="如 红 / 棕 / 灰" :maxlength="32" />
        </FormItem>
        <FormItem label="色值" required>
          <div class="wire-color-page__hex-field">
            <input
              type="color"
              class="wire-color-page__hex-picker"
              :value="/^#[0-9a-fA-F]{6}$/.test(baseForm.cssHex) ? baseForm.cssHex : '#000000'"
              @input="(e: Event) => (baseForm.cssHex = (e.target as HTMLInputElement).value)"
            />
            <Input
              v-model:value="baseForm.cssHex"
              class="wire-color-page__hex-input"
              placeholder="#rrggbb"
              :maxlength="7"
            />
          </div>
        </FormItem>
        <FormItem label="备注">
          <Input v-model:value="baseForm.remark" :maxlength="64" />
        </FormItem>
      </Form>
    </Modal>

    <!-- 新增别名 -->
    <Modal
      :open="aliasModalOpen"
      title="新增别名"
      :confirm-loading="aliasSaving"
      ok-text="保存"
      cancel-text="取消"
      @ok="saveAlias"
      @cancel="aliasModalOpen = false"
    >
      <Form layout="vertical">
        <FormItem label="别名原值" required>
          <Input
            v-model:value="aliasForm.alias"
            placeholder="图纸里出现的原始写法，如 R/B"
            :maxlength="32"
          />
        </FormItem>
        <FormItem label="指向基色" required>
          <Select
            v-model:value="aliasForm.colorCode"
            :options="enabledBaseOptions"
            :filter-option="filterOption"
            placeholder="选择基色"
            show-search
          />
        </FormItem>
      </Form>
    </Modal>
  </div>
</template>

<style scoped>
.wire-color-page__toolbar {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.wire-color-page__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
}

.wire-color-page__title::before {
  content: '';
  display: inline-block;
  width: 4px;
  height: 20px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
  vertical-align: middle;
  margin-right: 10px;
}

.wire-color-page__subtitle {
  margin: 4px 0 0 14px;
  color: var(--vc-text-muted);
  font-size: 12px;
}

.wire-color-page__toolbar-actions {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 4px;
  padding-top: 2px;
}

.wire-color-page__card {
  margin-bottom: 16px;
}

.wire-color-page__hint {
  font-size: 12px;
  color: var(--vc-text-muted);
}

.wire-color-page__count-hint {
  font-size: 12px;
  font-weight: 400;
  color: var(--vc-text-muted);
}

.wire-color-page__raw {
  font-weight: 600;
}

.wire-color-page__count {
  font-weight: 600;
  color: var(--vc-wire-red);
}

/* ---------------- 基色色卡网格 ---------------- */

.wire-color-page__base-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(152px, 1fr));
  gap: 12px;
}

.wire-color-page__base-card {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--vc-border);
  border-radius: var(--vc-radius);
  background: var(--vc-bg-panel);
  overflow: hidden;
  transition:
    box-shadow 0.15s ease,
    border-color 0.15s ease;
}

.wire-color-page__base-card:hover {
  border-color: var(--vc-border-strong);
  box-shadow: var(--vc-shadow);
}

.wire-color-page__base-card--disabled {
  opacity: 0.62;
}

.wire-color-page__base-swatch {
  position: relative;
  height: 44px;
  border-bottom: 1px solid var(--vc-border);
}

.wire-color-page__base-flag {
  position: absolute;
  top: 4px;
  right: 4px;
  padding: 0 6px;
  border-radius: 3px;
  background: rgba(255, 255, 255, 0.85);
  color: var(--vc-text-secondary);
  font-size: 11px;
  line-height: 18px;
}

.wire-color-page__base-body {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  padding: 8px 10px 4px;
}

.wire-color-page__base-name {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
}

.wire-color-page__base-name-zh {
  font-weight: 600;
  color: var(--vc-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wire-color-page__base-code {
  flex: 0 0 auto;
  padding: 0 6px;
  border-radius: 3px;
  background: var(--vc-primary-soft);
  color: var(--vc-primary);
  font-size: 12px;
  line-height: 18px;
}

.wire-color-page__base-hex {
  margin-top: 2px;
  color: var(--vc-text-muted);
  font-size: 11px;
  text-transform: uppercase;
}

.wire-color-page__base-actions {
  display: flex;
  justify-content: flex-end;
  gap: 4px;
  margin-top: auto;
}

.wire-color-page__base-actions :deep(.ant-btn-link) {
  padding: 2px 4px;
  font-size: 12px;
  height: auto;
}

/* ---------------- 别名分组 ---------------- */

.wire-color-page__alias-groups {
  display: flex;
  flex-direction: column;
}

.wire-color-page__alias-group {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 0;
  border-bottom: 1px dashed var(--vc-border);
}

.wire-color-page__alias-group:last-child {
  border-bottom: none;
}

.wire-color-page__alias-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.wire-color-page__alias-dot {
  width: 14px;
  height: 14px;
  border-radius: 3px;
  border: 1px solid var(--vc-border);
  flex: 0 0 auto;
}

.wire-color-page__alias-name {
  font-weight: 600;
  color: var(--vc-text);
}

.wire-color-page__alias-code {
  padding: 0 6px;
  border-radius: 3px;
  background: var(--vc-primary-soft);
  color: var(--vc-primary);
  font-size: 12px;
  line-height: 18px;
}

.wire-color-page__alias-flag {
  margin-right: 0;
  transform: scale(0.9);
  transform-origin: center;
}

.wire-color-page__alias-count {
  color: var(--vc-text-muted);
  font-size: 12px;
}

.wire-color-page__alias-add {
  margin-left: auto;
  padding: 0 4px;
  font-size: 12px;
  height: auto;
}

.wire-color-page__alias-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 0;
  padding-left: 22px;
}

.wire-color-page__alias-tag {
  margin-right: 8px;
  margin-bottom: 2px;
  cursor: pointer;
  user-select: none;
}

.wire-color-page__alias-tag:hover {
  opacity: 0.78;
}

.wire-color-page__legend {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--vc-border);
  color: var(--vc-text-muted);
  font-size: 12px;
}

.wire-color-page__legend :deep(.ant-tag) {
  margin-right: 4px;
  transform: scale(0.9);
  transform-origin: center;
}

.wire-color-page__empty {
  padding: 24px 0;
  text-align: center;
  color: var(--vc-text-muted);
  font-size: 13px;
}

/* ---------------- 色值输入（取色器 + hex） ---------------- */

.wire-color-page__hex-field {
  display: flex;
  align-items: center;
  gap: 8px;
}

.wire-color-page__hex-picker {
  width: 40px;
  height: 30px;
  padding: 0;
  border: 1px solid var(--vc-border);
  border-radius: 4px;
  background: none;
  cursor: pointer;
  flex: 0 0 auto;
}

.wire-color-page__hex-picker::-webkit-color-swatch-wrapper {
  padding: 2px;
}

.wire-color-page__hex-picker::-webkit-color-swatch {
  border: none;
  border-radius: 2px;
}

.wire-color-page__hex-input {
  flex: 1 1 auto;
  font-family: var(--vc-font-mono);
}
</style>
