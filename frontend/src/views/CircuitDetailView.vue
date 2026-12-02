<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, shallowRef, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { Button, Dropdown, Input, Menu, message, Modal, Select, Spin, Tooltip } from 'ant-design-vue'
import {
  ArrowLeftOutlined,
  BulbOutlined,
  BulbFilled,
  CompressOutlined,
  DeleteOutlined,
  DownloadOutlined,
  FullscreenExitOutlined,
  FullscreenOutlined,
  LinkOutlined,
  MinusOutlined,
  PlusOutlined,
  ReloadOutlined,
  RotateRightOutlined,
  SaveOutlined,
  ScissorOutlined,
  SwapOutlined,
  ZoomInOutlined,
} from '@ant-design/icons-vue'
import type { Node, TerminalData } from '@antv/x6'
import { getCircuitDiagram, updateCircuitDiagram } from '@/api/circuitController'
import { MODULE_PLUG_PORT_GROUPS } from '@/components/nodes/modulePlugPorts'
import { HARNESS_DEFAULT_LABELS } from '@/components/nodes/harnessPorts'
import CircuitDiagramViewer from '@/components/CircuitDiagramViewer.vue'
import CircuitSplitModal from '@/components/CircuitSplitModal.vue'
import {
  PALETTE_PART_GROUPS,
  findStandardPart,
  paletteNodeData,
  type StandardPart,
} from '@/constants/standard-parts'
import { useVcTheme } from '@/stores/vcTheme'
import {
  RELAY_PORT_GROUP_NAME,
  buildRelayPortItems,
  createRelayPortGroup,
} from '@/components/nodes/relayPorts'
import { exportGraphAsSvg } from '@/utils/svg-export'
import { toLongParam } from '@/utils/json'
import { shortenColorLabel } from '@/utils/color-label'
import { listBase } from '@/api/dictWireColorController'

const route = useRoute()
const router = useRouter()

const diagramId = computed(() => String(route.params.diagramId ?? ''))
const projectId = computed(() => String(route.query.projectId ?? ''))
const vehicleModelId = computed(() => String(route.query.vehicleModelId ?? ''))

const loading = ref(false)
/** 电路图数据：后端可能返回 JSON 字符串，请求层也会递归解析为对象，两者均兼容 */
const circuitJson = ref<string | Record<string, any> | any[]>('')
const diagramName = computed(() => String(route.query.diagramName ?? '电路图详情'))
const viewerRef = ref<InstanceType<typeof CircuitDiagramViewer> | null>(null)

/** 缩放比例 */
const zoomLevel = ref(100)

/** 全屏状态 */
const isFullscreen = ref(false)

/** 页面容器 ref，用于全屏切换 */
const pageRef = ref<HTMLDivElement>()

/** 浏览器全屏 API 类型补丁（vendor 前缀兼容，避免 any） */
interface FullscreenDocumentLike {
  readonly fullscreenElement: Element | null
  readonly webkitFullscreenElement?: Element | null
  readonly mozFullScreenElement?: Element | null
  readonly msFullscreenElement?: Element | null
  exitFullscreen(): Promise<void>
  webkitExitFullscreen?: () => Promise<void> | void
  mozCancelFullScreen?: () => Promise<void> | void
  msExitFullscreen?: () => Promise<void> | void
}

interface FullscreenElementLike {
  requestFullscreen(): Promise<void>
  webkitRequestFullscreen?: () => Promise<void> | void
  mozRequestFullScreen?: () => Promise<void> | void
  msRequestFullscreen?: () => Promise<void> | void
}

function getFullscreenElement(): Element | null {
  const d = document as FullscreenDocumentLike
  return (
    d.fullscreenElement ??
    d.webkitFullscreenElement ??
    d.mozFullScreenElement ??
    d.msFullscreenElement ??
    null
  )
}

async function requestPageFullscreen(el: Element): Promise<void> {
  const e = el as FullscreenElementLike
  const fn =
    e.requestFullscreen ??
    e.webkitRequestFullscreen ??
    e.mozRequestFullScreen ??
    e.msRequestFullscreen
  if (fn) {
    await fn.call(e)
  } else {
    throw new Error('当前浏览器不支持全屏 API')
  }
}

async function exitPageFullscreen(): Promise<void> {
  const d = document as FullscreenDocumentLike
  const fn =
    d.exitFullscreen ?? d.webkitExitFullscreen ?? d.mozCancelFullScreen ?? d.msExitFullscreen
  if (fn) {
    await fn.call(d)
  }
}

/** 同步浏览器全屏状态到组件（用户按 Esc 或浏览器原生退出时） */
function onFullscreenChange() {
  isFullscreen.value = !!getFullscreenElement()
}

/** 右键菜单状态：mode=cell 时针对单元格（删除），mode=blank 时针对空白画布（添加线束） */
const contextMenu = ref({
  visible: false,
  x: 0,
  y: 0,
  cellId: '',
  mode: 'cell' as 'cell' | 'blank',
  /** 被右键单元格的 shape，用于在「完整/非完整节点」之间互转 */
  shape: '',
})

/** 选中单元格的详细信息（用于右侧属性面板） */
const selectedCellInfo = ref<{ type: 'node' | 'edge' | null; data: Record<string, any> | null }>({
  type: null,
  data: null,
})

/**
 * 路径 / 查询参数解析后的 Long 入参（一律走 toLongParam 透传，禁止 Number 转换，避免雪花 ID 精度丢失）。
 * 非法（缺失、非纯整数、或字面量 "undefined"）时返回 undefined。
 */
const diagramIdParam = computed(() => toLongParam(diagramId.value))
const projectIdParam = computed(() => toLongParam(projectId.value))
const vehicleModelIdParam = computed(() => toLongParam(vehicleModelId.value))

/**
 * 参数是否齐备且合法。
 * 注意：不能只用 `!!` 做真值判断 —— 字符串 "undefined" 同样是真值，会一路放行到请求层，
 * 最终拼出 `/circuit/diagram/update/undefined`，后端把它转 Long 时直接抛
 * MethodArgumentTypeMismatchException。这里统一用 toLongParam 校验为纯整数后才放行。
 */
const hasValidParams = computed(
  () =>
    diagramIdParam.value !== undefined &&
    projectIdParam.value !== undefined &&
    vehicleModelIdParam.value !== undefined,
)

/** 参数非法时给出**指明具体字段**的提示，引导用户从列表页重新进入，绝不静默失败 */
function invalidParamMessage(): string {
  if (diagramIdParam.value === undefined) return '电路图 id 非法，请从列表页重新进入'
  if (projectIdParam.value === undefined) return '项目 id 非法，请从列表页重新进入'
  if (vehicleModelIdParam.value === undefined) return '车型 id 非法，请从列表页重新进入'
  return '缺少必要参数'
}

/**
 * 可添加的节点类型 = 标准配件目录（模型）的调色板视图。
 * 尺寸、颜色、连接桩策略、能力边界全部来自 `@/constants/standard-parts`；
 * 后端目录接口接上后在 load() 里 merge 进目录，这里与模板都不用改。
 */
const nodePalette = PALETTE_PART_GROUPS

/** 调色板预览框内边长（对应 .circuit-detail__palette-icon 36px 再留 3px 呼吸） */
const PALETTE_PREVIEW_BOX = 30
/** 宽扁符号（至CAN 102×13、双绞线 120×28、继电器 221.66×77.52…）在 30px 方框里会缩到看不清，
 *  图标框按需加宽到这个边长（宽 dimension），高度仍 36px —— 调色板 150px 宽里 60px 图标 + 省略号文案 */
const PALETTE_PREVIEW_BOX_WIDE = 46

/** 图标框边长：宽高比 > 2 的「宽扁」符号用加宽框，其余保持 36×36 方框 */
function paletteIconSize(item: StandardPart): number {
  return item.width > item.height * 2 ? PALETTE_PREVIEW_BOX_WIDE + 6 : 36
}

/** 图标框样式：宽扁符号加宽，避免预览缩得太小 */
function paletteIconStyle(item: StandardPart) {
  return { width: `${paletteIconSize(item)}px` }
}

/**
 * 预览容器样式：按节点真实尺寸渲染真组件，再等比缩进预览框（只缩不放）。
 * **绝对定位 + 居中**：预览的真实宽高（如至CAN 102×13）不能参与 flex 布局 ——
 * 否则会把 36px 图标框撑开、把右侧条目文案挤出调色板（曾表现为「至CAN系统原」被截断）。
 */
function palettePreviewStyle(item: StandardPart) {
  const boxW = paletteIconSize(item) - 6
  const scale = Math.min(boxW / item.width, PALETTE_PREVIEW_BOX / item.height, 1)
  return {
    position: 'absolute' as const,
    left: '50%',
    top: '50%',
    width: `${item.width}px`,
    height: `${item.height}px`,
    transform: `translate(-50%, -50%) scale(${scale})`,
  }
}

/** 画布容器 ref：拖拽落点判定 / 点选放置都需要 */
const canvasWrapperRef = ref<HTMLDivElement>()

/* ==================================================================
 * 调色板 → 画布：节点放置交互
 *
 * 这里**刻意不使用 HTML5 原生拖拽**（draggable / dragstart / dragover / drop）。
 * 原生拖拽在下列环境里会完全不工作，而且失败时是静默的（松手后什么都没发生）：
 *   - 触屏设备：触摸手势不会派发 dragstart；
 *   - 触控板 / 精密指针：手势容易被浏览器判定为滚动或长按；
 *   - 远程桌面 / 虚拟机 / 部分浏览器扩展：drop 协商失败，dragover 之后不派发 drop。
 * 改用 Pointer Events：鼠标、触控板、触控笔、触屏走**同一条**代码路径，
 * 配合 setPointerCapture 保证指针移出元素后事件仍回到同一目标。
 *
 * 同时提供一条**完全不依赖拖拽**的通路：点选调色板项 → 再点画布落图（键盘 Enter 直接落在画布中心）。
 * 只要画布可用，就一定能把节点加上去。
 * ================================================================== */

/** 按下后位移超过该像素才算「拖拽」，否则视为点击（点选放置） */
const PALETTE_DRAG_THRESHOLD = 4

interface PalettePress {
  item: StandardPart
  el: HTMLElement
  pointerId: number
  startX: number
  startY: number
  moved: boolean
}

/** 当前按下的调色板项（尚未判定是拖拽还是点击） */
let palettePress: PalettePress | null = null

/** 拖拽幽灵元素（跟随指针；坐标直写 DOM，避免 60fps 触发 Vue 渲染） */
const paletteGhostRef = ref<HTMLDivElement>()
/** 正在拖拽的调色板项（驱动幽灵显隐与源项样式；shallowRef：目录项按身份比较，不需要深层响应式） */
const draggingPaletteItem = shallowRef<StandardPart | null>(null)
/** 指针是否位于画布区域内（驱动落点高亮） */
const pointerOverCanvas = ref(false)
/** 已点选、等待点击画布落图的项 */
const armedPaletteItem = shallowRef<StandardPart | null>(null)

/** 屏幕坐标是否落在画布容器内 */
function isPointInCanvas(clientX: number, clientY: number): boolean {
  const wrapper = canvasWrapperRef.value
  if (!wrapper) return false
  const r = wrapper.getBoundingClientRect()
  return clientX >= r.left && clientX <= r.right && clientY >= r.top && clientY <= r.bottom
}

/** 在画布中心放置（键盘通路：不依赖任何指针操作） */
function placePaletteItemAtCenter(item: StandardPart) {
  const wrapper = canvasWrapperRef.value
  if (!wrapper) {
    placePaletteNode(item, 0, 0)
    return
  }
  const r = wrapper.getBoundingClientRect()
  armedPaletteItem.value = null
  placePaletteNode(item, Math.round(r.left + r.width / 2), Math.round(r.top + r.height / 2))
}

/** 调色板项按下：只记起点，暂不进入拖拽（避免把普通点击误判成拖拽） */
function onPalettePointerDown(item: StandardPart, e: PointerEvent) {
  // 鼠标只响应左键；触屏/触控笔的 button 亦为 0
  if (e.pointerType === 'mouse' && e.button !== 0) return
  const el = e.currentTarget as HTMLElement
  palettePress = {
    item,
    el,
    pointerId: e.pointerId,
    startX: e.clientX,
    startY: e.clientY,
    moved: false,
  }
  // 关键：捕获指针。指针移出调色板（甚至移出窗口）后，pointermove / pointerup
  // 依然会回到这个元素，不会因为「松手时不在源元素上」而丢掉落图时机。
  try {
    el.setPointerCapture(e.pointerId)
  } catch {
    /* 个别环境不支持捕获，退化为普通事件流 */
  }
}

function onPalettePointerMove(e: PointerEvent) {
  const press = palettePress
  if (!press || e.pointerId !== press.pointerId) return
  const dx = e.clientX - press.startX
  const dy = e.clientY - press.startY
  if (!press.moved) {
    if (Math.hypot(dx, dy) < PALETTE_DRAG_THRESHOLD) return
    press.moved = true
    draggingPaletteItem.value = press.item
    document.body.classList.add('vc-palette-dragging')
  }
  const ghost = paletteGhostRef.value
  if (ghost) {
    ghost.style.transform = `translate3d(${e.clientX + 14}px, ${e.clientY + 14}px, 0)`
  }
  pointerOverCanvas.value = isPointInCanvas(e.clientX, e.clientY)
}

/** 结束一次按下：cancelled=true 表示被系统抢走手势（滚动等），此时不落图 */
function endPalettePress(e: PointerEvent, cancelled: boolean) {
  const press = palettePress
  if (!press || e.pointerId !== press.pointerId) return
  palettePress = null
  try {
    press.el.releasePointerCapture(e.pointerId)
  } catch {
    /* noop */
  }
  const wasDragging = press.moved
  draggingPaletteItem.value = null
  pointerOverCanvas.value = false
  document.body.classList.remove('vc-palette-dragging')
  if (cancelled) return

  if (wasDragging) {
    // 松手点必须在画布内，否则视为取消：绝不出现「落在视野外、看不见」的情况
    if (!isPointInCanvas(e.clientX, e.clientY)) {
      message.info('已取消：节点需要放在左侧画布区域内')
      return
    }
    placePaletteNode(press.item, e.clientX, e.clientY)
    return
  }
  // 未移动 → 视为点击：进入「点选待放置」模式（拖拽不可用的环境也能加节点）
  armPaletteItem(press.item)
}

function onPalettePointerUp(e: PointerEvent) {
  endPalettePress(e, false)
}

function onPalettePointerCancel(e: PointerEvent) {
  endPalettePress(e, true)
}

/** 点选 / 取消点选某个调色板项 */
function armPaletteItem(item: StandardPart) {
  if (armedPaletteItem.value?.shape === item.shape) {
    armedPaletteItem.value = null
    return
  }
  armedPaletteItem.value = item
  message.info(`已选择「${item.label}」：点击左侧画布即可放置（Esc 取消）`)
}

/** 键盘通路：Enter / Space 直接把节点放在画布中心 */
function onPaletteKeydown(item: StandardPart, e: KeyboardEvent) {
  if (e.key === 'Enter' || e.key === ' ' || e.key === 'Spacebar') {
    e.preventDefault()
    placePaletteItemAtCenter(item)
  }
}

/** 画布点击：点选态下就地落图；未点选时仅关闭右键菜单 */
function onCanvasClick(e: MouseEvent) {
  closeContextMenu()
  const item = armedPaletteItem.value
  if (!item) return
  if (!isPointInCanvas(e.clientX, e.clientY)) return
  armedPaletteItem.value = null
  placePaletteNode(item, e.clientX, e.clientY)
}

/** 新增节点的连接桩样式：圆点 + 端口 id 文本，与查看器端口样式保持一致 */
const PALETTE_PORT_MARKUP = [
  { tagName: 'circle', selector: 'circle' },
  { tagName: 'text', selector: 'label' },
  { tagName: 'text', selector: 'defLabel' },
]

const PALETTE_PORT_CIRCLE = {
  r: 2.5,
  magnet: true,
  stroke: '#8aa2c8',
  strokeWidth: 1.2,
  fill: 'transparent',
}

const PALETTE_PORT_LABEL = {
  fontSize: 9,
  fill: '#000000',
  textVerticalAnchor: 'middle',
  pointerEvents: 'none',
}

const PALETTE_PORT_GROUPS: Record<string, any> = {
  top: {
    position: 'top',
    markup: PALETTE_PORT_MARKUP,
    attrs: {
      circle: PALETTE_PORT_CIRCLE,
      label: { ...PALETTE_PORT_LABEL, textAnchor: 'middle', y: -8 },
      defLabel: { ...PALETTE_PORT_LABEL, textAnchor: 'middle', y: 11 },
    },
  },
  bottom: {
    position: 'bottom',
    markup: PALETTE_PORT_MARKUP,
    attrs: {
      circle: PALETTE_PORT_CIRCLE,
      label: { ...PALETTE_PORT_LABEL, textAnchor: 'middle', y: 10 },
      defLabel: { ...PALETTE_PORT_LABEL, textAnchor: 'middle', y: -11 },
    },
  },
}

/**
 * 对接插件的调色板端口分组：布局与 {@link PALETTE_PORT_GROUPS} 完全一致，但**不画圆点**。
 *
 * 口径与查看器侧 `CircuitDiagramViewer.TERMINAL_PORT_GROUPS` 相同：
 * `stroke:'none'` 去掉圆环描边、`fill:'transparent'` **保留命中区域**（transparent 是有效
 * 色值，指针事件照常派发）→ hover / 吸附 / 拖线能力一个不少。
 * ⚠️ 两处必须同步改：只改一边会出现「放置当下有圆环、重开图后没有」的不一致。
 */
const PALETTE_TERMINAL_PORT_GROUPS: Record<string, any> = Object.fromEntries(
  Object.entries(PALETTE_PORT_GROUPS).map(([name, group]) => [
    name,
    {
      ...group,
      attrs: {
        ...(group as any).attrs,
        circle: { r: 2.5, magnet: true, stroke: 'none', fill: 'transparent' },
      },
    },
  ]),
)

/**
 * 为新增节点生成连接桩（一条连线落到一个连接桩）。
 * 分支判断依据是目录项的 `portStrategy`（模型），不再按 shape 字符串硬编码：
 * - `top-bottom`：上/下两个连接桩（对接插件桩上不展示端口 id，pinNo 画在本体内部；
 *   且 `showPortCircle:false` 时连圆点也不画——线直接连在插件本体上，连接能力保留）；
 * - `single-top`：有且只有一个上方连接桩、桩上不出文字（接地，与查看器渲染后端数据的口径一致）；
 * - `symbol-fixed`：位置由符号固定，落在各引脚引线与外框的交点（继电器，见 relayPorts）；
 * - `none`：不生成连接桩（双绞线标记、绞接点）。
 */
function buildPalettePorts(item: StandardPart) {
  if (item.portStrategy === 'none') {
    return undefined
  }
  if (item.portStrategy === 'symbol-fixed') {
    return {
      groups: {
        ...PALETTE_PORT_GROUPS,
        [RELAY_PORT_GROUP_NAME]: createRelayPortGroup(PALETTE_PORT_MARKUP, PALETTE_PORT_LABEL),
      },
      items: buildRelayPortItems(),
    }
  }
  if (item.portStrategy === 'single-top') {
    return {
      groups: PALETTE_PORT_GROUPS,
      items: [{ id: '1', group: 'top', attrs: { label: { text: '' } } }],
    }
  }
  const groups = ['top', 'bottom']
  // 连接桩样式（模型驱动）：对接插件不画圆点（PALETTE_TERMINAL_PORT_GROUPS）；
  // 模块框画 mini 元件插头（MODULE_PLUG_PORT_GROUPS，与查看器载入侧同源）；其余形状照旧显示圆环
  let portGroups: Record<string, any> = PALETTE_PORT_GROUPS
  if (item.showPortCircle === false) portGroups = PALETTE_TERMINAL_PORT_GROUPS
  else if (item.plugPorts) portGroups = MODULE_PLUG_PORT_GROUPS
  return {
    groups: portGroups,
    items: [0, 1].map((i) => ({
      id: String(i + 1),
      group: groups[i % groups.length]!,
      attrs: { label: { text: item.showPortLabel ? String(i + 1) : '' } },
    })),
  }
}

/** 刷新属性面板中选中节点的连接桩列表 */
function refreshPanelPorts(node: Node) {
  const info = selectedCellInfo.value
  if (info.type === 'node' && info.data) {
    info.data.ports = node.getPorts().map((p) => ({ id: p.id, group: p.group }))
  }
}

/** 连接桩方向中文展示名 */
const PORT_GROUP_LABELS: Record<string, string> = {
  top: '上方',
  bottom: '下方',
  left: '左边',
  right: '右边',
  [RELAY_PORT_GROUP_NAME]: '引脚',
}

/** 连接桩位置由符号固定、不支持手动增删的节点（继电器：引脚引线 × 外框交点） */
function isFixedPortNode(shape: unknown): boolean {
  const s = String(shape || '')
  // 继电器：连接桩固定在「引脚引线 × 外框」交点；
  // 电源节点（shape=circuit-power）：连接桩由线号数量派生（每根线左右各一），
  // 不支持手动增删，改线号即可
  return s === 'circuit-relay' || s === 'circuit-power'
}

/** 连接桩方向优先级：接地节点仅上方，其余节点上/下 */
function portGroupOrder(shape: string): string[] {
  if (shape === 'circuit-ground') {
    return ['top']
  }
  return ['top', 'bottom']
}

/** 当前选中节点可添加连接桩的方向选项 */
const availablePortGroups = computed(() => {
  const info = selectedCellInfo.value
  if (info.type !== 'node') return []
  return portGroupOrder(String(info.data?.shape || ''))
})

/** 获取节点中未被占用的连接桩方向（同侧多个连接桩由 X6 自动均分排布） */
function nextPortGroup(node: Node): string {
  const order = portGroupOrder(node.shape)
  const used = new Set(node.getPorts().map((p) => p.group))
  return order.find((g) => !used.has(g)) || order[0]!
}

/** 生成节点内不重复的新连接桩 ID（数字递增） */
function nextPortId(node: Node): string {
  let n = node.getPorts().length + 1
  while (node.getPorts().some((p) => p.id === String(n))) {
    n += 1
  }
  return String(n)
}

/** 手动添加连接桩：可指定方向（不指定时自动分配未占用方向） */
function handleAddPort(targetGroup?: string) {
  const info = selectedCellInfo.value
  if (info.type !== 'node' || !info.data?.id || !viewerRef.value) return
  const graph = viewerRef.value.getGraph()
  const cell = graph?.getCellById(info.data.id)
  if (!graph || !cell || !cell.isNode()) return
  // 双绞线节点不支持连接桩（其端口分组可能缺失，也避免误添加）
  if (cell.shape === 'circuit-twisted') {
    message.warning('双绞线节点不支持添加连接桩')
    return
  }
  // 绞接点为原生实心圆，无端口、无标签、无文字
  if (cell.shape === 'circle') {
    message.warning('绞接点不支持添加连接桩')
    return
  }
  // 继电器连接桩由符号固定（各引脚引线 × 外框交点），位置不可随意指定
  if (isFixedPortNode(cell.shape)) {
    message.warning('继电器的连接桩由符号固定，不能手动添加')
    return
  }
  // 接地节点有且只有一个上方连接桩，已存在时不允许再添加（删除后可重新添加）
  if (cell.shape === 'circuit-ground' && cell.getPorts().length >= 1) {
    message.warning('接地节点只能有一个连接桩')
    return
  }
  const group = targetGroup || nextPortGroup(cell)
  const id = nextPortId(cell)
  // 对接插件不展示端口 id 文本（pinNo 绘制在插件本体内部）；接地连接桩同样不出文字；
  // 新增符号（元件插头 / 转接符）同为符号类，桩上也不出文字（编号/说明画在符号旁）
  const showLabel =
    cell.shape !== 'circuit-terminal' &&
    cell.shape !== 'circuit-ground' &&
    cell.shape !== 'circuit-element-plug' &&
    cell.shape !== 'circuit-jump-can' &&
    cell.shape !== 'circuit-jump-lin'
  cell.addPort({
    id,
    group,
    attrs: { label: { text: showLabel ? id : '' } },
  })
  refreshPanelPorts(cell)
  message.success(`已在${PORT_GROUP_LABELS[group] || group}添加连接桩`)
}

/** 添加连接桩下拉菜单点击 */
function onAddPortMenuClick({ key }: { key: string | number }) {
  handleAddPort(String(key))
}

/** 删除连接桩：同时移除连接到该桩的导线 */
function handleRemovePort(portId: string) {
  const info = selectedCellInfo.value
  if (info.type !== 'node' || !info.data?.id || !viewerRef.value) return
  const graph = viewerRef.value.getGraph()
  const cell = graph?.getCellById(info.data.id)
  if (!graph || !cell || !cell.isNode()) return
  // 继电器连接桩由符号固定（各引脚引线 × 外框交点），删掉就没有对应引脚了
  if (isFixedPortNode(cell.shape)) {
    message.warning('继电器的连接桩由符号固定，不能删除')
    return
  }
  // 与改名同理：删导线 + 删桩是多个模型操作，包成一个 batch，
  // 保证一次 Ctrl+Z 把「桩和它的导线」一起撤销
  // （否则会先复活导线、桩还缺着，出现引用不存在端口的悬挂连线）。
  graph.startBatch('remove-port')
  try {
    // 先移除端点落在该连接桩上的导线，避免悬挂连线
    for (const edge of graph.getConnectedEdges(cell)) {
      const source = edge.getSource() as Record<string, any>
      const target = edge.getTarget() as Record<string, any>
      if (
        (source?.cell === cell.id && source.port === portId) ||
        (target?.cell === cell.id && target.port === portId)
      ) {
        graph.removeCell(edge)
      }
    }
    cell.removePort(portId)
  } finally {
    graph.stopBatch('remove-port')
  }
  refreshPanelPorts(cell)
  message.success('已删除连接桩')
}

/**
 * 把「节点中心」夹取回当前可视区域内（留边距），并换算成节点左上角坐标。
 * 可视区域 = 画布尺寸 / 缩放，再按平移量反向偏移；全部走 X6 公开 API。
 * 这样即使指针贴着画布边缘（或缩放很小），新图元也一定落在看得见的地方。
 */
function resolveNodePosition(
  graph: any,
  centerX: number,
  centerY: number,
  width: number,
  height: number,
): { x: number; y: number } {
  // 画布尺寸：优先取 X6 自己的容器（与 graph.resize 的入参同源），取不到再退回画布外层容器。
  // 注意 `graph.size` 是 SizeManager 实例（无 width/height getter），不要当属性读。
  const el: HTMLElement | undefined = graph.container || canvasWrapperRef.value || undefined
  const cw = el?.clientWidth ?? 0
  const ch = el?.clientHeight ?? 0
  if (cw <= 0 || ch <= 0) {
    return { x: centerX - width / 2, y: centerY - height / 2 }
  }
  const scale = graph.zoom() || 1
  const t = graph.translate()
  const margin = 12
  const left = -t.tx / scale + margin
  const top = -t.ty / scale + margin
  const right = (-t.tx + cw) / scale - margin
  const bottom = (-t.ty + ch) / scale - margin
  const clamp = (v: number, min: number, max: number) =>
    max < min ? (min + max) / 2 : Math.min(Math.max(v, min), max)
  const cx = clamp(centerX, left + width / 2, right - width / 2)
  const cy = clamp(centerY, top + height / 2, bottom - height / 2)
  return { x: cx - width / 2, y: cy - height / 2 }
}

/**
 * 在指定屏幕坐标处放置一个调色板节点。
 *
 * 落点换算**必须**用 `clientToLocal(clientX, clientY)`（视口坐标 → 图坐标）。
 * 不要先把 clientX/Y 减掉画布容器的 rect 再喂给 `pageToLocal`：后者内部还会再减一次
 * 该容器自身的页面偏移，等于把容器的视口偏移多减一遍，图元会落到指针**左上方**
 * `(容器 left / scale, 容器 top / scale)` 处。实测容器偏移 (220, 96)、缩放 0.271 时
 * 偏差高达 (813, 355) 图单位 → 图元直接落在可见区域之外，被容器 `overflow:hidden` 裁掉，
 * 现象就是「拖得动、放不下、松手后画布上什么都没出现」（见 `.workbuddy/tmp/dnd-drop-verify.html`）。
 *
 * 任何一环失败都**显式提示 + 打日志**，不再静默 return —— 静默失败在界面上
 * 就是「拖得动、松手什么都没发生」，是最难排查的一类问题。
 */
function placePaletteNode(item: StandardPart, clientX: number, clientY: number): boolean {
  const graph = viewerRef.value?.getGraph()
  if (!graph) {
    message.error('画布尚未就绪，暂时无法添加节点')
    console.warn('[落图失败] graph 未创建', { shape: item.shape, clientX, clientY })
    return false
  }

  try {
    const local = graph.clientToLocal(clientX, clientY)
    const { x, y } = resolveNodePosition(graph, local.x, local.y, item.width, item.height)

    // 顶层 id 与 data.id 保持一致，避免后续按 id 定位节点失败（如连接桩增删/改名）
    const nodeId = `${item.shape}-${Date.now()}`

    graph.addNode({
      id: nodeId,
      x,
      y,
      width: item.width,
      height: item.height,
      shape: item.shape,
      // 原生形状（绞接点实心圆等）的 attrs 由目录声明（nativeAttrs），圆点旁不写名称
      ...(item.nativeAttrs ? { attrs: item.nativeAttrs } : {}),
      // 新增节点携带连接桩，支持从连接桩拖出连线（一条线对应一个连接桩）
      ports: buildPalettePorts(item),
      // 落图 data 的唯一口径：调色板 label 只是**条目文案**，对「画布文字由业务编号驱动」的形状
      // （见 paletteLabelIsNotName：保险丝 / 对接插件 / 元件插头 / 继电器 / 接地 / 绞接点）
      // 一律留空不写，避免新增时把条目文案当编号画出来；用户改名走属性面板即时生效。详见 paletteNodeData。
      data: paletteNodeData(item, nodeId),
    })
    // 成功反馈：让「加上了没有」一眼可见，不必靠肉眼在画面上找
    message.success(`已添加「${item.label}」`)
    return true
  } catch (err) {
    message.error('添加节点失败，请查看控制台')
    console.error('[落图失败] addNode 抛错', {
      shape: item.shape,
      clientX,
      clientY,
      err,
    })
    return false
  }
}

/** 点击节点或导线：显示属性面板 */
function onCellClick(info: { type: 'node' | 'edge'; data: Record<string, any> }) {
  selectedCellInfo.value = info
  // 导线：顺带取一次线色详情（外层/内层/标注），供属性面板回显
  refreshEdgeColorInfo()
}

/** 编辑节点名称：同步更新画布上的节点显示 */
function handleNodeNameChange(e: Event) {
  // ant-design-vue 的 change 事件传递的是 Event 对象，需从 target 取输入值
  const value = (e.target as HTMLInputElement)?.value ?? ''
  const info = selectedCellInfo.value
  if (info.type !== 'node' || !info.data?.id || !viewerRef.value) return
  const graph = viewerRef.value.getGraph()
  const cell = graph?.getCellById(info.data.id)
  if (!cell) return
  const name = String(value).trim()
  info.data.label = name
  info.data.name = name
  cell.setData({ label: name, name })
  // rect 兜底节点的文本在 attrs.label 上，需同步更新（含副标题）
  if (cell.shape === 'rect') {
    const d = cell.getData() || {}
    const subText = [d.componentNumber, d.pinNumber].filter(Boolean).join(' · ')
    cell.setAttrByPath('label/text', subText ? `${name}\n${subText}` : name)
  }
}

/** 连接桩元数据类型：`@antv/x6` 根包不导出 PortMetadata，按其 getPorts() 的返回元素推导 */
type X6Port = ReturnType<Node['getPorts']>[number]

/**
 * 把连接桩输入框的显示值拉回当前 id。
 *
 * 拒绝路径（空值 / 重名）必须手动改 DOM：`:value="port.id"` 没变，Vue 不会重写 input，
 * 否则框里会一直显示被拒绝的那个值（用户以为已经改成功了）。
 */
function resetPortInput(e: Event, portId: string) {
  const input = e.target as HTMLInputElement | null
  if (input && input.value !== portId) input.value = portId
}

/**
 * 编辑连接桩 ID（**按面板序号**定位端口）。
 *
 * ⚠️ 三条铁律（都是实际踩过的坑）：
 * 1. **按序号取旧 id**：`cell.getPorts()[index]`。模板里渲染的 `port.id` 是渲染期快照，
 *    改名的瞬间就失效；序号在同一次改名里是不变的。
 * 2. **模板必须显式传 `$event`**：`@blur="fn(idx, $event)"`。若写成柯里化工厂 `@blur="fn(port.id)"`，
 *    Vue 3 会把它编译成「调用 fn 生成闭包后丢弃」，真正的处理器永远不会执行 ——
 *    表现就是「改了没反应」（连模型都没变）。
 * 3. **改名三步走**：`insertPort(新桩)` → 关联边 `setSource/setTarget` 重指 → `removePort(旧桩)`。
 *    🚫 绝不能用 `setPortProp(oldId,'id',newId)`：改名那一瞬间边仍引用旧 id，X6 会**立刻删掉**这些边
 *    （导线直接消失，且事后已无法找回）。
 *
 * 提交时机只绑 `@blur` + `@press-enter`：antd 的 `change` 是**逐字符**触发的，
 * 逐字改名会在打字中途重建输入框（后续字符丢失 + antd 内部报 null）。
 */
function handlePortIdChangeByIndex(index: number, e: Event) {
  const info = selectedCellInfo.value
  if (info.type !== 'node' || !info.data?.id || !viewerRef.value) return
  const graph = viewerRef.value.getGraph()
  const cell = graph?.getCellById(info.data.id) as Node | null
  if (!graph || !cell || !cell.isNode()) return

  const ports = cell.getPorts() as X6Port[]
  const oldPort = ports[index]
  if (!oldPort?.id) return
  const oldPortId = String(oldPort.id)
  const newId = String((e.target as HTMLInputElement)?.value ?? '').trim()

  if (!newId) {
    message.warning('连接桩 ID 不能为空')
    resetPortInput(e, oldPortId)
    return
  }
  // 幂等：回车后紧跟的失焦会再触发一次，此时序号上的 id 已是新值 → 直接返回
  if (newId === oldPortId) return
  if (ports.some((p) => String(p.id) === newId)) {
    message.warning('连接桩 ID 已存在')
    resetPortInput(e, oldPortId)
    return
  }

  // 新桩定义：原位替换旧桩（group/args/position/data 原样带过去）。
  // 端口标签只在它「镜像 id」时同步改字（label.text === 旧 id）。
  // 电源 / 接地 / 元件插头 / 对接插件（pinNo）桩上不出 id 文字（label.text 为 '' 或压根没有），
  // 改名不应把字补回来。
  const oldLabel = (oldPort as any).attrs?.label?.text
  const labelMirrorsId = oldLabel != null && String(oldLabel) === oldPortId
  const portAttrs = JSON.parse(JSON.stringify((oldPort as any).attrs ?? {})) as Record<string, any>
  const newPortDef = {
    id: newId,
    group: oldPort.group,
    ...(oldPort.args ? { args: JSON.parse(JSON.stringify(oldPort.args)) } : {}),
    ...(oldPort.position ? { position: JSON.parse(JSON.stringify(oldPort.position)) } : {}),
    ...(oldPort.data ? { data: JSON.parse(JSON.stringify(oldPort.data)) } : {}),
    attrs: {
      ...portAttrs,
      ...(labelMirrorsId ? { label: { ...portAttrs.label, text: newId } } : {}),
    },
  }

  // 模型操作 + 历史登记都收在 viewer 的一条自定义命令里：一次 Ctrl+Z 完整还原，
  // 且撤销 / 重走都不会误删导线。原先「插新桩 → 重指导线 → 删旧桩」三步各自入栈，
  // 一次 Ctrl+Z 只回退第三步，旧桩与新桩同时留在节点上 —— 插头 / 元件节点上
  // 就表现为「多出一个插头形连接桩」。
  const ok = viewerRef.value?.renamePort(cell.id, oldPortId, newId, newPortDef as any)
  if (!ok) {
    message.error('连接桩 ID 更新失败')
    return
  }

  refreshPanelPorts(cell)
  message.success('连接桩 ID 已更新')
}

/** 保存状态 */
const saving = ref(false)

/**
 * 是否有未保存修改（退出前提示用）。
 *
 * 以 History 的 `history:add` 为信号：X6 每往撤销栈记一条命令就置 true —— 拖动、
 * 改连接桩、改线号、增删图元等一切模型变更都走这条路；而**载入不走**（viewer 的
 * render() 期间禁用 History），所以打开图不会误报。保存成功后置 false。
 */
const unsavedChanges = ref(false)
/** 「离开前是否保存」弹窗 */
const leaveModalOpen = ref(false)
/** 路由守卫截住的 next：点完弹窗按钮再放行 */
let pendingLeaveNext: ((to?: any) => void) | null = null

/** 关闭标签页 / 刷新：浏览器只给原生确认框（按钮不可定制），有未保存改动时拦住 */
function onBeforeUnload(e: BeforeUnloadEvent) {
  if (!unsavedChanges.value) return
  e.preventDefault()
  // Chrome 需要显式设置 returnValue 才会弹窗
  e.returnValue = ''
}

/** 站内跳走（返回列表 / 去别的页面）：弹「保存并离开 / 不保存离开 / 取消」 */
onBeforeRouteLeave((_to: unknown, _from: unknown, next: (to?: any) => void) => {
  if (!unsavedChanges.value) {
    next()
    return
  }
  pendingLeaveNext = next
  leaveModalOpen.value = true
})

function cancelLeave() {
  leaveModalOpen.value = false
  pendingLeaveNext = null
}

function finishLeave() {
  leaveModalOpen.value = false
  const next = pendingLeaveNext
  pendingLeaveNext = null
  next?.()
}

/** 保存并离开：保存失败就留在原地（不放行），避免"以为存了其实没有" */
async function confirmLeaveAndSave() {
  const ok = await handleSave()
  if (!ok) return
  finishLeave()
}

/** 不保存直接离开 */
function confirmLeaveWithoutSave() {
  finishLeave()
}

/** 保存当前画布内容到后端 */
async function saveCanvas(): Promise<boolean> {
  if (!hasValidParams.value) {
    message.error(invalidParamMessage())
    return false
  }
  const graph = viewerRef.value?.getGraph()
  if (!graph) return false
  saving.value = true
  try {
    // 走 viewer 的序列化入口：连线颜色标注会先还原为原文（绿色），避免把画布上的缩写（绿）存进后端
    const json = viewerRef.value?.getSerializableJSON() ?? ''
    // updateCircuitDiagram：路径参数**只能**是电路图 id（生成代码从 params.id 取值拼路径），
    // 名称 / 车型 / JSON 放请求体。此前把 id 错放进 body、路径里没有 id，
    // 拼出 `/circuit/diagram/update/undefined`，后端转 Long 抛 MethodArgumentTypeMismatchException。
    await updateCircuitDiagram(
      // 路径参数原样透传，避免雪花ID/大整数精度丢失
      { id: diagramIdParam.value as number },
      {
        name: diagramName.value,
        // 车型 id 一并回传：后端 vehicleModelId 为 null 时不更新（不会清空），传当前值语义更完整
        vehicleModelId: vehicleModelIdParam.value as number,
        circuitDiagramJson: json,
      },
    )
    message.success('保存成功')
    unsavedChanges.value = false
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
    return false
  } finally {
    saving.value = false
  }
}

function handleSave(): Promise<boolean> {
  return saveCanvas()
}

/* ----------------------------- 拆分电路图 ----------------------------- */

const splitOpen = ref(false)

/** 拆分规划读的是库里的 JSON，不是画布快照 → 先保存再开弹窗，否则预览与用户看到的画布不一致 */
async function handleOpenSplit() {
  if (!hasValidParams.value) {
    message.error(invalidParamMessage())
    return
  }
  const saved = await saveCanvas()
  if (saved) splitOpen.value = true
}

/** 拆完回列表页：新图与源图同级，留在当前画布没有意义（源图未改动） */
function handleSplitDone() {
  splitOpen.value = false
  router.push({ name: 'circuit' })
}

/** 点击空白处：关闭右键菜单 + 恢复添加节点面板 */
function onBlankClick() {
  contextMenu.value.visible = false
  selectedCellInfo.value = { type: null, data: null }
}

/** 画布事件监听：右键菜单 */
function setupGraphEvents() {
  const graph = viewerRef.value?.getGraph()
  if (!graph) return
  // 任何进了撤销栈的模型变更都算"未保存"（载入期间 History 是禁用的，不会误报）
  graph.on('history:add', () => {
    unsavedChanges.value = true
  })
  // 右键单元格：菜单显示「删除」+（仅对两种元件节点）互转
  graph.on('cell:contextmenu', ({ cell, e }) => {
    e.preventDefault()
    // 右键拖动 = 平移画布，不弹菜单
    if (viewerRef.value?.consumeRightPan?.()) return
    contextMenu.value = {
      visible: true,
      x: e.clientX,
      y: e.clientY,
      cellId: cell.id,
      mode: 'cell',
      shape: (cell as any).shape || '',
    }
  })
  // 右键空白画布：菜单显示「添加线束」（在点击处就地添加）
  graph.on('blank:contextmenu', ({ e }) => {
    e.preventDefault()
    // 右键拖动 = 平移画布，不弹菜单
    if (viewerRef.value?.consumeRightPan?.()) return
    contextMenu.value = {
      visible: true,
      x: e.clientX,
      y: e.clientY,
      cellId: '',
      mode: 'blank',
      shape: '',
    }
  })
}

/** 右键菜单 - 在点击处添加线束图元 */
function handleAddHarness() {
  const graph = viewerRef.value?.getGraph()
  if (!graph || !viewerRef.value) return
  // 与「拖拽新增节点」同一套换算：右键菜单记录的是 e.clientX/Y（视口坐标）→ clientToLocal
  const local = graph.clientToLocal(contextMenu.value.x, contextMenu.value.y)
  const ids = viewerRef.value.addHarness(local)
  closeContextMenu()
  if (ids.length) {
    message.success(`已添加线束（${ids.length} 条导线，可连到其中任意一条的任意位置）`)
    // 展开属性面板：以其中一条线为例（线束的每根线都是独立导线）
    const first = graph.getCellById(ids[0]!) as any
    if (first) {
      graph.resetSelection(ids)
      onCellClick({
        type: 'edge',
        data: {
          source: first.getSource(),
          target: first.getTarget(),
          labels: first.getLabels(),
          ...(first.getData() || {}),
          id: first.id,
        },
      })
    }
  }
}

/**
 * 编辑电源节点（circuit-power）某一行的线号（30A / 30B / IG1…）。
 *
 * 线号住在 `data.labels`，HarnessNode 按它渲染每行左右两端的文字；连接桩 id 是
 * **下标式**的（L1/R1…）与线号文本无关，所以改线号不动端口、已连接的导线不受影响。
 *
 * ⚠️ 必须用 `setData({ labels })`（或 `cell.prop('data/labels', …)`），
 * **不能**写 `cell.setProp('data/labels', labels)`：X6 的 `setProp(key, value)` 在
 * key 为字符串时直接 `store.set('data/labels', …)`，**不做路径解析**，
 * 结果是把 `data/labels` 当成一个顶层属性塞进去，`data.labels` 纹丝不动
 * （画布上文字不变，但会往 toJSON 里多写一份垃圾字段）。
 *
 * setData 默认按深合并：只改 labels，其余 data 字段不动；改动自动进撤销栈
 * （Ctrl+Z 可回退），Vue 形状节点 `effect:['data']` 触发重渲染，
 * 保存时随 node.data 一并回传（导出 SVG 的 buildHarnessSvg 也读它）。
 */
function handlePowerLabelChange(index: number, e: Event) {
  const info = selectedCellInfo.value
  if (info.type !== 'node' || info.data?.shape !== 'circuit-power' || !info.data?.id || !viewerRef.value) return
  const graph = viewerRef.value.getGraph()
  const cell = graph?.getCellById(info.data.id) as Node | null
  if (!graph || !cell) return
  // 没显式 labels 的节点按默认线号渲染，首次编辑即把默认值落库（端口 id 不受影响）
  const labels = Array.isArray(info.data.labels) && info.data.labels.length
    ? [...info.data.labels]
    : [...HARNESS_DEFAULT_LABELS]
  if (index < 0 || index >= labels.length) return
  const text = String((e.target as HTMLInputElement)?.value ?? '').trim()
  if (!text) {
    message.warning('线号不能为空')
    resetPortInput(e, String(labels[index] ?? ''))
    return
  }
  if (text === String(labels[index])) return
  if (labels.some((l, i) => i !== index && String(l) === text)) {
    message.warning('线号已存在')
    resetPortInput(e, String(labels[index] ?? ''))
    return
  }
  labels[index] = text
  cell.setData({ labels })
  info.data.labels = labels
}

/**
 * 电源节点第 row 行、某一侧（左/右）的连接桩 ID —— 供「线束明细」表格回显。
 *
 * <p>优先按约定命名 `L{row+1}` / `R{row+1}` 找（用户在别处改过名时仍能对上位置）；
 * 找不到再退回**顺序定位**：每行左右各一，第 row 行的左桩 = `ports[row*2]`、右桩 = `ports[row*2+1]`
 * （`renamePort` 是原位替换，不会打乱顺序）。
 */
function powerPortIdOf(row: number, side: 'left' | 'right'): string {
  const ports = (selectedCellInfo.value.data?.ports ?? []) as Array<{ id?: string }>
  const canonical = `${side === 'left' ? 'L' : 'R'}${row + 1}`
  const hit = ports.find((p) => String(p.id ?? '') === canonical)
  if (hit) return String(hit.id)
  const idx = row * 2 + (side === 'left' ? 0 : 1)
  return ports[idx]?.id != null ? String(ports[idx].id) : ''
}

/**
 * 编辑电源节点第 row 行某一侧的连接桩 ID。
 *
 * <p>直接复用通用的 {@link handlePortIdChangeByIndex}：校验（空值/重名）、
 * `viewer.renamePort` 的「先迁导线再改端口数组」、撤销栈登记、面板刷新全在里面。
 * 这里只负责把「第几行 + 哪一侧」翻译成 `ports` 数组下标。
 */
function handlePowerPortIdChange(row: number, side: 'left' | 'right', e: Event) {
  const info = selectedCellInfo.value
  if (info.type !== 'node' || info.data?.shape !== 'circuit-power' || !info.data?.id || !viewerRef.value) return
  const graph = viewerRef.value.getGraph()
  const cell = graph?.getCellById(info.data.id) as Node | null
  if (!graph || !cell) return
  const ports = cell.getPorts() as Array<{ id?: string }>
  const canonical = `${side === 'left' ? 'L' : 'R'}${row + 1}`
  let index = ports.findIndex((p) => String(p.id ?? '') === canonical)
  if (index < 0) index = row * 2 + (side === 'left' ? 0 : 1)
  if (index < 0 || index >= ports.length) return
  handlePortIdChangeByIndex(index, e)
}

/** 编辑线束某一根横线的线号：同步画布标签与节点 data（供保存/回显） */
function handleHarnessWireNumberChange(e: Event) {
  const value = (e.target as HTMLInputElement)?.value ?? ''
  const info = selectedCellInfo.value
  if (info.type !== 'edge' || !info.data?.isHarness || !viewerRef.value) return
  const graph = viewerRef.value.getGraph()
  const edge = graph?.getCellById(String(info.data.id)) as any
  if (!edge) return
  const text = value.trim()
  edge.setLabels([
    { attrs: { label: { text, fontSize: 11, fill: '#111827', textAnchor: 'end' } }, position: 0 },
  ])
  edge.setData(
    { ...(edge.getData() || {}), wireNumber: text, label: text, name: text },
    { overwrite: true },
  )
  info.data.wireNumber = text
  info.data.label = text
}

/* ============ 导线颜色 ============ */

/**
 * 线色字典拉取失败时的兜底基色（与后端 `WireStyleResolver` 内置表 / `dict_wire_color` 同口径）。
 * 字典正常时以字典为准，用户在「线色字典」页新增的颜色会直接出现在下拉里。
 */
const FALLBACK_WIRE_COLORS: API.DictWireColor[] = [
  { colorCode: 'R', nameZh: '红', cssHex: '#CC0000' },
  { colorCode: 'BK', nameZh: '黑', cssHex: '#000000' },
  { colorCode: 'G', nameZh: '绿', cssHex: '#00CC00' },
  { colorCode: 'B', nameZh: '蓝', cssHex: '#0033CC' },
  { colorCode: 'W', nameZh: '白', cssHex: '#CCCCCC' },
  { colorCode: 'Y', nameZh: '黄', cssHex: '#CCCC00' },
  { colorCode: 'BR', nameZh: '棕', cssHex: '#8B4513' },
  { colorCode: 'GR', nameZh: '灰', cssHex: '#888888' },
  { colorCode: 'O', nameZh: '橙', cssHex: '#FF8800' },
  { colorCode: 'P', nameZh: '紫', cssHex: '#9932CC' },
  { colorCode: 'LG', nameZh: '浅绿', cssHex: '#90EE90' },
  { colorCode: 'SB', nameZh: '天蓝', cssHex: '#87CEEB' },
  { colorCode: 'PK', nameZh: '粉', cssHex: '#FF69B4' },
]

const wireColorDict = ref<API.DictWireColor[]>([])

async function loadWireColorDict() {
  try {
    // 必须带车型：不带就只有通用模板的 13 个基色，车型里覆盖过的色值（比如把「白色」改成红）
    // 在属性面板里会一直显示模板的值，看起来像「配置改了没生效」
    const res = await listBase({
      enabledOnly: true,
      vehicleModelId: vehicleModelIdParam.value,
    })
    wireColorDict.value = (res?.data ?? []).filter((c) => !!c.cssHex)
  } catch {
    // 字典不可用时降级为内置基色，不阻断改色
    wireColorDict.value = []
  }
}

/** 下拉选项：色码 + 中文名 + 色块 */
const wireColorOptions = computed(() => {
  const source = wireColorDict.value.length ? wireColorDict.value : FALLBACK_WIRE_COLORS
  return source.map((c) => {
    const name = String(c.nameZh || c.colorCode || '')
    return {
      value: String(c.colorCode || name),
      label: name,
      hex: String(c.cssHex || '#333333'),
    }
  })
})

/** 选中导线的线色信息（外层 / 内层 / 标注原文）：双色线由画布按「同端点成对」的规则给出 */
interface EdgeColorInfo {
  edgeId: string
  isHarness: boolean
  mainEdgeId: string
  subEdgeId: string | null
  outerHex: string
  outerName: string
  innerHex?: string
  innerName?: string
  area?: string
}

const edgeColorInfo = ref<EdgeColorInfo | null>(null)

/** 从画布取当前选中导线的线色（点选导线后、改色后都要刷新） */
function refreshEdgeColorInfo() {
  const info = selectedCellInfo.value
  const id = String(info.data?.id ?? '')
  edgeColorInfo.value =
    info.type === 'edge' && id && viewerRef.value
      ? ((viewerRef.value.getWireColorInfo(id) as EdgeColorInfo | null) ?? null)
      : null
}

const outerColorHex = computed(() => edgeColorInfo.value?.outerHex || '#333333')
const innerColorHex = computed(() => edgeColorInfo.value?.innerHex || '')
/** 线色对应的色码：下拉回显用（按色值匹配，后端下发的线色也能自动选中对应基色） */
function colorCodeOf(hex: string): string | undefined {
  if (!hex) return undefined
  const key = hex.toLowerCase()
  return wireColorOptions.value.find((o) => o.hex.toLowerCase() === key)?.value
}
const outerColorCode = computed(() => colorCodeOf(outerColorHex.value))
const innerColorCode = computed(() => colorCodeOf(innerColorHex.value))

/** 把线色写到画布 + 刷新面板（inner 传 null 表示取消内层色） */
function applyWireColors(payload: {
  outer?: { hex: string; name?: string; code?: string }
  inner?: { hex: string; name?: string; code?: string } | null
}) {
  const info = selectedCellInfo.value
  const id = String(info.data?.id ?? '')
  if (info.type !== 'edge' || !id || !viewerRef.value) return
  // 取消内层色会删掉副边，而当前选中的可能正是副边：先记下主边，改完再切回去
  const mainEdgeId = edgeColorInfo.value?.mainEdgeId ?? id
  if (!viewerRef.value.updateWireColors(id, payload)) return

  if (info.data) {
    if (payload.outer?.hex) {
      info.data.stroke = payload.outer.hex
      info.data.cssHex = payload.outer.hex
    }
    if (payload.inner === null) {
      info.data.innerHex = undefined
    } else if (payload.inner?.hex) {
      info.data.innerHex = payload.inner.hex
    }
  }
  if (!viewerRef.value.getWireColorInfo(id) && mainEdgeId) {
    reselectWire(mainEdgeId)
  }
  refreshEdgeColorInfo()
}

/** 改色后把选中项切到指定导线（内层色被清空时，原先选中的副边已经不存在了） */
function reselectWire(edgeId: string) {
  const edge = viewerRef.value?.getGraph()?.getCellById(edgeId) as any
  if (!edge) return
  selectedCellInfo.value = {
    type: 'edge',
    data: {
      source: edge.getSource(),
      target: edge.getTarget(),
      labels: edge.getLabels(),
      ...(edge.getData() || {}),
      stroke: edge.attr('line/stroke'),
      id: edge.id,
    },
  }
}

/** 外层（主色）：选字典色 → 线色 + 标注一起改；自定义色 → 只改线色 */
function onOuterColorSelect(value: unknown) {
  const code = value == null ? '' : String(value)
  const option = wireColorOptions.value.find((o) => o.value === code)
  if (!option) return
  applyWireColors({ outer: { hex: option.hex, name: option.label, code: option.value } })
}

function onOuterColorCustom(e: Event) {
  const hex = String((e.target as HTMLInputElement)?.value ?? '').trim()
  if (!/^#[0-9a-f]{6}$/i.test(hex)) return
  applyWireColors({ outer: { hex } })
}

/** 内层（辅色）：选字典色 → 内层线色 + 标注一起改；清空 → 回到单色线 */
function onInnerColorSelect(value: unknown) {
  const code = value == null ? '' : String(value)
  if (!code) {
    onInnerColorClear()
    return
  }
  const option = wireColorOptions.value.find((o) => o.value === code)
  if (!option) return
  applyWireColors({ inner: { hex: option.hex, name: option.label, code: option.value } })
}

function onInnerColorCustom(e: Event) {
  const hex = String((e.target as HTMLInputElement)?.value ?? '').trim()
  if (!/^#[0-9a-f]{6}$/i.test(hex)) return
  applyWireColors({ inner: { hex } })
}

function onInnerColorClear() {
  if (!edgeColorInfo.value?.innerHex) return
  applyWireColors({ inner: null })
}

/** 关闭右键菜单 */
function closeContextMenu() {
  contextMenu.value.visible = false
}

/** 右键菜单 - 删除 */
function handleContextDelete() {
  if (!contextMenu.value.cellId || !viewerRef.value) return
  viewerRef.value.removeCellById(contextMenu.value.cellId)
  // 清除属性面板
  selectedCellInfo.value = { type: null, data: null }
  closeContextMenu()
  message.success('已删除')
}

/** 右键菜单 - 在「完整元件 / 非完整元件」之间互转 */
function handleConvertComponent() {
  const id = contextMenu.value.cellId
  if (!id || !viewerRef.value) {
    closeContextMenu()
    return
  }
  viewerRef.value.convertComponentShape(id)
  closeContextMenu()
}

/** 当前右键节点是否声明了「转换」能力，菜单文案直接取目录（不硬编码 shape 对） */
const componentConvert = computed(() => {
  const capabilities = findStandardPart(contextMenu.value.shape)?.capabilities
  if (capabilities?.convertsTo) {
    return { canConvert: true, label: capabilities.convertLabel ?? '转换节点' }
  }
  return { canConvert: false, label: '' }
})

/**
 * 右键菜单 - 调整元件插头朝向（顺时针循环 down → left → up → right）。
 * 图形/尺寸/端口/已连接的边由 viewer 的 `rotateElementPlug` 同源迁移。
 */
function handleRotateElementPlug() {
  const id = contextMenu.value.cellId
  if (!id || !viewerRef.value) {
    closeContextMenu()
    return
  }
  viewerRef.value.rotateElementPlug(id)
  closeContextMenu()
}

/** 当前右键节点是否声明了「调整朝向」能力（与「转换」同一套目录模型） */
const elementPlugRotate = computed(() => {
  const capabilities = findStandardPart(contextMenu.value.shape)?.capabilities
  return { canRotate: capabilities?.rotatable === true }
})

/**
 * 编辑导线线径（自由文本）：只改画布标注 + `data.wireGauge`（随 diagram_json 保存），
 * 不回写线束台账；颜色段原样保留，留空则去掉线径段。
 */
function handleWireGaugeChange(e: Event) {
  const info = selectedCellInfo.value
  const id = String(info.data?.id ?? '')
  if (info.type !== 'edge' || !info.data || !id || info.data.isHarness || !viewerRef.value) return
  const text = String((e.target as HTMLInputElement)?.value ?? '').trim()
  // 回车与失焦都会触发本函数：值没变就不重写标签，避免一次编辑进两步撤销栈
  if (text === String(edgeColorInfo.value?.area ?? '').trim()) return
  if (!viewerRef.value.setEdgeWireGauge(id, text)) return
  info.data.wireGauge = text || undefined
  refreshEdgeColorInfo()
}

/** 删除当前选中的节点或连线 */
function deleteSelected() {
  if (!viewerRef.value) return
  const cells = viewerRef.value.getSelectedCells()
  if (cells.length === 0) return
  for (const cell of cells) {
    viewerRef.value.removeCellById(cell.id)
  }
  // 清除属性面板
  selectedCellInfo.value = { type: null, data: null }
  message.success(`已删除 ${cells.length} 项`)
}

async function fetchDiagram() {
  if (!hasValidParams.value) {
    message.error(invalidParamMessage())
    return
  }
  loading.value = true
  // 重新载入：以服务端数据为基准，未保存标记先清零（render 期间 History 禁用，不会又被置 true）
  unsavedChanges.value = false
  try {
    const res = await getCircuitDiagram({
      // 路径参数一律走 toLongParam 透传，避免把雪花ID/大整数用 Number 转换导致精度丢失
      projectId: projectIdParam.value as number,
      vehicleModelId: vehicleModelIdParam.value as number,
      diagramId: diagramIdParam.value as number,
    })
    circuitJson.value = res.data ?? ''
    if (!circuitJson.value) {
      message.warning('暂无电路图数据')
    } else {
      // 数据加载完成后，等待 viewer 渲染再注册事件
      nextTick(() => {
        nextTick(() => {
          setupGraphEvents()
        })
      })
    }
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取电路图失败')
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  fetchDiagram()
  // 导线属性面板的线色下拉（不阻塞画布加载，失败时内部降级为内置基色）
  loadWireColorDict()
  window.addEventListener('keydown', handleKeydown)
  // 关闭标签页 / 刷新前，有未保存改动时弹浏览器原生确认框
  window.addEventListener('beforeunload', onBeforeUnload)
  // 兜底：指针在窗口外松开、或被系统抢走手势（滚动 / 多任务切换）时，
  // 保证拖拽状态一定被清理，不会残留成「幽灵跟着指针不放」。
  window.addEventListener('pointerup', onPalettePointerUp)
  window.addEventListener('pointercancel', onPalettePointerCancel)
  document.addEventListener('fullscreenchange', onFullscreenChange)
  document.addEventListener('webkitfullscreenchange', onFullscreenChange)
})

/**
 * 修复：右侧面板在「调色板 150px」与「属性面板 190px」之间通过 v-if 互斥切换，
 * 画布容器宽度会即时变化。X6 autoResize:false 时，自身 ResizeObserver 的回调
 * 偶尔晚一拍触发，导致旧尺寸画布（比当前容器宽 ~40px）覆盖属性面板左侧文字。
 * 这里在 selection 切换后等 DOM 更新完毕，强制调用 viewer.syncSize() 同步一次。
 */
watch(
  () => selectedCellInfo.value.type,
  async () => {
    await nextTick()
    const viewer: any = viewerRef.value
    viewer?.syncSize?.()
  },
)

/**
 * 全屏切换后容器尺寸发生跳跃（普通模式 → fixed 100vh），
 * X6 的 ResizeObserver 偶尔晚一拍触发，导致 fitContent 仍按旧尺寸缩放，
 * 图中留下大面积空白。在 isFullscreen 变化后等 DOM 更新完毕主动 fitView 一次。
 */
watch(
  () => isFullscreen.value,
  async () => {
    await nextTick()
    // 给 CSS transition / 浏览器 layout 一帧时间
    requestAnimationFrame(() => {
      const viewer: any = viewerRef.value
      // 先同步画布尺寸到新的容器尺寸，再 fit，否则 X6 仍按旧尺寸计算缩放
      viewer?.syncSize?.()
      viewer?.fitView?.()
      // 兜底：ResizeObserver 触发后再适配一次
      window.setTimeout(() => {
        if (viewer?.syncSize) viewer.syncSize()
        if (viewer?.fitView) viewer.fitView()
      }, 200)
    })
  },
)

onUnmounted(() => {
  window.removeEventListener('keydown', handleKeydown)
  window.removeEventListener('beforeunload', onBeforeUnload)
  window.removeEventListener('pointerup', onPalettePointerUp)
  window.removeEventListener('pointercancel', onPalettePointerCancel)
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  document.removeEventListener('webkitfullscreenchange', onFullscreenChange)
})

function handleKeydown(e: KeyboardEvent) {
  if (e.key === 'Escape') {
    // 点选待放置态优先取消，避免「随手点一下画布就多出一个节点」
    if (armedPaletteItem.value) {
      armedPaletteItem.value = null
      return
    }
    if (isFullscreen.value) {
      if (getFullscreenElement()) {
        exitPageFullscreen().catch(() => {})
      } else {
        isFullscreen.value = false
      }
      return
    }
    if (contextMenu.value.visible) {
      closeContextMenu()
      return
    }
  }
  // 编辑快捷键（Mac 上 Ctrl 对应 Cmd）：S 保存 / Z 撤销 / Y·Shift+Z 重做 / A 全选
  if ((e.ctrlKey || e.metaKey) && !e.altKey) {
    const key = e.key.toLowerCase()
    if (key === 's') {
      // 保存不挑焦点（输入框里按同样保存），并阻止浏览器「保存网页」对话框
      e.preventDefault()
      // 与工具栏按钮一致：正在保存时忽略重复触发，避免并发提交
      if (!saving.value) void handleSave()
      return
    }
    // 撤销 / 重做 / 全选要避开输入控件：这三个组合键在输入框里是原生文本操作
    const tag = (e.target as HTMLElement)?.tagName
    const inTextInput = tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT'
    if (!inTextInput) {
      if (key === 'z' && !e.shiftKey) {
        e.preventDefault()
        if (!viewerRef.value?.undo()) message.info('没有可撤销的操作')
        return
      }
      if (key === 'y' || (key === 'z' && e.shiftKey)) {
        e.preventDefault()
        if (!viewerRef.value?.redo()) message.info('没有可重做的操作')
        return
      }
      if (key === 'a') {
        e.preventDefault()
        viewerRef.value?.selectAll()
        return
      }
    }
  }
  // Delete / Backspace 删除选中节点或连线
  if (e.key === 'Delete' || e.key === 'Backspace') {
    // 避免在输入框中触发
    const tag = (e.target as HTMLElement)?.tagName
    if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return
    deleteSelected()
  }
}

/** 放大 */
function handleZoomIn() {
  viewerRef.value?.zoomIn()
}

/** 缩小 */
function handleZoomOut() {
  viewerRef.value?.zoomOut()
}

/** 适应画布 */
function handleFitView() {
  viewerRef.value?.fitView()
}

/** 实际大小（100%，聚焦入口） */
function handleZoomActual() {
  viewerRef.value?.zoomToActual()
}

/**
 * 应用框架主题切换（浅色 / 暗色）。
 *
 * 只换页面/面板/工具栏/弹窗；**画布不动** —— 画布底色、端口圆点、线色、标注字色
 * 都是岚图标准契约值，且必须与 SVG 导出一致（见 styles/theme.css 文件头铁律）。
 */
const { isDark, toggleTheme } = useVcTheme()

/** 同步画布真实缩放比例到百分比显示（含滚轮缩放、按钮缩放、自动适配） */
function handleScaleChange(scale: number) {
  zoomLevel.value = Math.round(scale * 100)
}

/** 自动布局 */
function handleAutoLayout() {
  viewerRef.value?.autoLayout()
  message.success('自动布局完成')
}

/** 导出当前画布为 SVG 并下载 */
function handleExportSvg() {
  const graph = viewerRef.value?.getGraph()
  if (!graph) {
    message.warning('画布尚未就绪，无法导出')
    return
  }
  const name = diagramName.value.replace(/[\\/:*?"<>|]/g, '_').trim() || 'circuit-diagram'
  try {
    exportGraphAsSvg(graph, name)
    message.success('SVG 已导出')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '导出 SVG 失败')
  }
}

/** 切换全屏：优先调用浏览器原生全屏 API，不支持或失败时回退到 CSS 固定全屏 */
async function toggleFullscreen() {
  const el = pageRef.value
  if (!el) return
  try {
    if (getFullscreenElement()) {
      await exitPageFullscreen()
    } else {
      await requestPageFullscreen(el)
    }
  } catch (err) {
    console.warn('浏览器全屏 API 不可用，回退到 CSS 固定全屏', err)
    isFullscreen.value = !isFullscreen.value
  }
}

/** 返回电路图列表 */
function goBack() {
  router.push({ name: 'circuit' })
}
</script>

<template>
  <div ref="pageRef" class="circuit-detail" :class="{ 'circuit-detail--fullscreen': isFullscreen }">
    <!-- 顶部工具栏 -->
    <div class="circuit-detail__toolbar">
      <div class="circuit-detail__toolbar-left">
        <Button @click="goBack">
          <template #icon>
            <ArrowLeftOutlined />
          </template>
          返回
        </Button>
        <div class="circuit-detail__divider" />
        <h3 class="circuit-detail__title">{{ diagramName }}</h3>
      </div>

      <div class="circuit-detail__toolbar-right">
        <div class="circuit-detail__zoom-group">
          <Tooltip title="缩小">
            <Button
              type="text"
              size="small"
              :disabled="zoomLevel <= 20"
              aria-label="缩小"
              @click="handleZoomOut"
            >
              <template #icon>
                <MinusOutlined />
              </template>
            </Button>
          </Tooltip>
          <span class="circuit-detail__zoom-value">{{ zoomLevel }}%</span>
          <Tooltip title="放大">
            <Button
              type="text"
              size="small"
              :disabled="zoomLevel >= 300"
              aria-label="放大"
              @click="handleZoomIn"
            >
              <template #icon>
                <PlusOutlined />
              </template>
            </Button>
          </Tooltip>
          <Tooltip title="适应画布">
            <Button type="text" size="small" aria-label="适应画布" @click="handleFitView">
              <template #icon>
                <CompressOutlined />
              </template>
            </Button>
          </Tooltip>
          <Tooltip title="实际大小">
            <Button type="text" size="small" aria-label="实际大小" @click="handleZoomActual">
              <template #icon>
                <ZoomInOutlined />
              </template>
            </Button>
          </Tooltip>
        </div>

        <div class="circuit-detail__divider" />

        <Tooltip title="自动布局">
          <Button type="text" size="small" @click="handleAutoLayout">
            <template #icon>
              <ReloadOutlined />
            </template>
            自动布局
          </Button>
        </Tooltip>

        <Button type="text" size="small" :loading="saving" @click="handleSave">
          <template #icon>
            <SaveOutlined />
          </template>
          保存
        </Button>

        <Tooltip placement="bottom" title="先保存当前画布，再按关键词或自动把这张图拆成多张">
          <Button type="text" size="small" @click="handleOpenSplit">
            <template #icon>
              <ScissorOutlined />
            </template>
            拆分
          </Button>
        </Tooltip>

        <Button type="text" size="small" @click="handleExportSvg">
          <template #icon>
            <DownloadOutlined />
          </template>
          导出SVG
        </Button>

        <Tooltip :title="isFullscreen ? '退出全屏' : '全屏'">
          <Button
            type="text"
            size="small"
            :aria-label="isFullscreen ? '退出全屏' : '全屏'"
            @click="toggleFullscreen"
          >
            <template #icon>
              <FullscreenExitOutlined v-if="isFullscreen" />
              <FullscreenOutlined v-else />
            </template>
          </Button>
        </Tooltip>

        <div class="circuit-detail__divider" />

        <!-- 应用框架主题（画布不参与，见 handleToggleTheme 注释） -->
        <Tooltip :title="isDark ? '切换到浅色' : '切换到暗色'">
          <Button
            type="text"
            size="small"
            class="circuit-detail__theme-toggle"
            :aria-label="isDark ? '切换到浅色' : '切换到暗色'"
            :aria-pressed="isDark"
            @click="toggleTheme"
          >
            <template #icon>
              <BulbFilled v-if="isDark" />
              <BulbOutlined v-else />
            </template>
          </Button>
        </Tooltip>
      </div>
    </div>

    <!-- 主体区域：画布 + 右侧节点面板 -->
    <div class="circuit-detail__body">
      <!-- 画布区域 -->
      <div
        ref="canvasWrapperRef"
        class="circuit-detail__canvas-wrapper"
        :class="{
          'is-drop-target': pointerOverCanvas && !!draggingPaletteItem,
          'is-armed': !!armedPaletteItem,
        }"
        @click="onCanvasClick"
      >
        <Spin :spinning="loading" tip="加载电路图中...">
          <div class="circuit-detail__canvas">
            <CircuitDiagramViewer
              v-if="circuitJson"
              ref="viewerRef"
              :circuit-json="circuitJson"
              @cell-click="onCellClick"
              @blank-click="onBlankClick"
              @right-pan="closeContextMenu"
              @scale-change="handleScaleChange"
            />
            <div v-else-if="!loading" class="circuit-detail__empty">
              <ZoomInOutlined class="circuit-detail__empty-icon" />
              <p>暂无电路图数据</p>
            </div>
          </div>
        </Spin>
      </div>

      <!-- 右侧属性面板：显示选中节点/导线的详细信息 -->
      <div
        v-if="selectedCellInfo.type && selectedCellInfo.data"
        class="circuit-detail__props-panel"
      >
        <div class="circuit-detail__props-header">
          <span class="circuit-detail__props-title">
            <LinkOutlined v-if="selectedCellInfo.type === 'edge'" />
            {{ selectedCellInfo.type === 'node' ? '节点属性' : '导线属性' }}
          </span>
        </div>
        <div class="circuit-detail__props-body">
          <div class="circuit-detail__props-item" v-if="selectedCellInfo.data.id">
            <span class="circuit-detail__props-label">ID</span>
            <span class="circuit-detail__props-value">{{ selectedCellInfo.data.id }}</span>
          </div>
          <div class="circuit-detail__props-item" v-if="selectedCellInfo.type === 'node'">
            <span class="circuit-detail__props-label">名称（可编辑）</span>
            <Input
              size="small"
              :value="selectedCellInfo.data.label || selectedCellInfo.data.name"
              placeholder="请输入节点名称"
              @change="handleNodeNameChange"
            />
          </div>
          <!-- 电源节点（circuit-power）是一个整体：一束并排导线，每根的两端各一个连接桩。
               所以属性面板按「行」组织 —— 一行 = 线号 + 左桩 ID + 右桩 ID，
               选中后一次看全、一处改完，不用在「线号」和「连接桩」两个区块之间来回对。
               （通用的「连接桩（ID 可编辑）」列表对电源节点隐藏，避免同一批桩出现两次） -->
          <div
            class="circuit-detail__props-item"
            v-if="selectedCellInfo.type === 'node' && selectedCellInfo.data.shape === 'circuit-power'"
          >
            <span class="circuit-detail__props-label">线束明细（线号 / 左右连接桩 ID）</span>
            <div class="circuit-detail__power-head">
              <span class="circuit-detail__power-head-index">#</span>
              <span class="circuit-detail__power-head-no">线号</span>
              <span class="circuit-detail__power-head-port">左桩</span>
              <span class="circuit-detail__power-head-port">右桩</span>
            </div>
            <div class="circuit-detail__power-grid">
              <div
                v-for="(no, i) in selectedCellInfo.data.labels?.length
                  ? selectedCellInfo.data.labels
                  : HARNESS_DEFAULT_LABELS"
                :key="i"
                class="circuit-detail__power-row"
              >
                <span class="circuit-detail__power-label-index">{{ Number(i) + 1 }}</span>
                <Input
                  size="small"
                  class="circuit-detail__power-no"
                  :value="no"
                  :placeholder="`第 ${Number(i) + 1} 行`"
                  @blur="handlePowerLabelChange(Number(i), $event)"
                  @press-enter="handlePowerLabelChange(Number(i), $event)"
                />
                <Input
                  size="small"
                  class="circuit-detail__power-port"
                  :value="powerPortIdOf(Number(i), 'left')"
                  placeholder="左桩 ID"
                  @blur="handlePowerPortIdChange(Number(i), 'left', $event)"
                  @press-enter="handlePowerPortIdChange(Number(i), 'left', $event)"
                />
                <Input
                  size="small"
                  class="circuit-detail__power-port"
                  :value="powerPortIdOf(Number(i), 'right')"
                  placeholder="右桩 ID"
                  @blur="handlePowerPortIdChange(Number(i), 'right', $event)"
                  @press-enter="handlePowerPortIdChange(Number(i), 'right', $event)"
                />
              </div>
            </div>
          </div>
          <!-- 线束横线（每条都是一根真实导线）：编辑这一根的线号 -->
          <div
            class="circuit-detail__props-item"
            v-if="selectedCellInfo.type === 'edge' && selectedCellInfo.data.isHarness"
          >
            <span class="circuit-detail__props-label">线号（双击画布文字可直接改）</span>
            <Input
              size="small"
              :value="selectedCellInfo.data.wireNumber || selectedCellInfo.data.label || ''"
              placeholder="如 30A / IG1"
              @change="handleHarnessWireNumberChange"
            />
          </div>
          <!-- 外层颜色（主色）：从线色字典里选（同时改线色与颜色标注），或自定义任意色值 -->
          <div class="circuit-detail__props-item" v-if="selectedCellInfo.type === 'edge'">
            <span class="circuit-detail__props-label">{{
              selectedCellInfo.data.isHarness ? '导线颜色' : '外层颜色（主色）'
            }}</span>
            <div class="circuit-detail__color-row">
              <span class="circuit-detail__color-swatch" :style="{ background: outerColorHex }" />
              <Select
                size="small"
                class="circuit-detail__color-select"
                :value="outerColorCode"
                :options="wireColorOptions"
                placeholder="选择线色"
                @change="onOuterColorSelect"
              >
                <template #option="{ value, label, hex }">
                  <span class="circuit-detail__color-option">
                    <span class="circuit-detail__color-swatch" :style="{ background: hex }" />
                    <span>{{ label }}</span>
                    <span class="circuit-detail__color-code">{{ value }}</span>
                  </span>
                </template>
              </Select>
              <input
                class="circuit-detail__color-input"
                type="color"
                :value="outerColorHex"
                title="自定义外层颜色"
                @input="onOuterColorCustom"
              />
            </div>
          </div>
          <!-- 内层颜色（辅色）：双色线的细线；留空即回到单色线 -->
          <div
            class="circuit-detail__props-item"
            v-if="selectedCellInfo.type === 'edge' && !selectedCellInfo.data.isHarness"
          >
            <span class="circuit-detail__props-label">内层颜色（辅色，可留空）</span>
            <div class="circuit-detail__color-row">
              <span
                class="circuit-detail__color-swatch"
                :class="{ 'is-empty': !innerColorHex }"
                :style="{ background: innerColorHex || 'transparent' }"
              />
              <Select
                size="small"
                class="circuit-detail__color-select"
                :value="innerColorCode"
                :options="wireColorOptions"
                placeholder="无（单色线）"
                allow-clear
                @change="onInnerColorSelect"
              >
                <template #option="{ value, label, hex }">
                  <span class="circuit-detail__color-option">
                    <span class="circuit-detail__color-swatch" :style="{ background: hex }" />
                    <span>{{ label }}</span>
                    <span class="circuit-detail__color-code">{{ value }}</span>
                  </span>
                </template>
              </Select>
              <input
                class="circuit-detail__color-input"
                type="color"
                :value="innerColorHex || '#cccccc'"
                title="自定义内层颜色"
                @input="onInnerColorCustom"
              />
            </div>
          </div>
          <!-- 线径（自由文本）：只改画布标注 + 保存数据，不回写线束台账；留空则去掉线径段 -->
          <div
            class="circuit-detail__props-item"
            v-if="selectedCellInfo.type === 'edge' && !selectedCellInfo.data.isHarness && edgeColorInfo"
          >
            <span class="circuit-detail__props-label">线径（可编辑）</span>
            <Input
              size="small"
              :value="edgeColorInfo.area || ''"
              placeholder="如 0.5、0.75、2×0.5"
              @blur="handleWireGaugeChange"
              @press-enter="handleWireGaugeChange"
            />
          </div>
          <div
            class="circuit-detail__props-item"
            v-if="
              selectedCellInfo.type === 'node' &&
              selectedCellInfo.data.shape !== 'circuit-twisted' &&
              selectedCellInfo.data.shape !== 'circle' &&
              // 电源节点的连接桩已经并进上面那张「线束明细」表（按行 × 左右），
              // 这里再列一遍会出现同一批桩两个入口，改哪个都容易让人犯迷糊
              selectedCellInfo.data.shape !== 'circuit-power'
            "
          >
            <span class="circuit-detail__props-label">连接桩（ID 可编辑）</span>
            <div class="circuit-detail__port-list">
              <div
                v-for="(port, idx) in selectedCellInfo.data.ports"
                :key="port.id"
                class="circuit-detail__port-row"
              >
                <span class="circuit-detail__port-group">{{
                  PORT_GROUP_LABELS[port.group] || port.group
                }}</span>
                <Input
                  size="small"
                  :value="port.id"
                  placeholder="连接桩 ID"
                  @blur="handlePortIdChangeByIndex(Number(idx), $event)"
                  @press-enter="handlePortIdChangeByIndex(Number(idx), $event)"
                />
                <Tooltip v-if="!isFixedPortNode(selectedCellInfo.data.shape)" title="删除连接桩">
                  <Button
                    type="text"
                    size="small"
                    danger
                    class="circuit-detail__port-remove"
                    aria-label="删除连接桩"
                    @click="handleRemovePort(port.id)"
                  >
                    <template #icon>
                      <DeleteOutlined />
                    </template>
                  </Button>
                </Tooltip>
              </div>
              <div
                v-if="!selectedCellInfo.data.ports || !selectedCellInfo.data.ports.length"
                class="circuit-detail__port-empty"
              >
                暂无连接桩，点击下方按钮添加
              </div>
            </div>
            <Dropdown v-if="!isFixedPortNode(selectedCellInfo.data.shape)" :trigger="['click']">
              <Button type="dashed" size="small" block class="circuit-detail__port-add">
                <template #icon>
                  <PlusOutlined />
                </template>
                添加连接桩
              </Button>
              <template #overlay>
                <Menu @click="onAddPortMenuClick">
                  <Menu.Item v-for="g in availablePortGroups" :key="g">
                    添加至{{ PORT_GROUP_LABELS[g] || g }}
                  </Menu.Item>
                </Menu>
              </template>
            </Dropdown>
            <!-- 固定桩节点（继电器 / 电源节点）：连接桩由符号或线号派生，不支持手动增删 -->
            <div v-else class="circuit-detail__port-empty">
              {{
                selectedCellInfo.data.shape === 'circuit-power'
                  ? '连接桩由线号数量派生，每根线左右各一个（改线号即可调整）'
                  : '连接桩固定在符号的引脚引线 × 外框交点'
              }}
            </div>
          </div>
          <div
            class="circuit-detail__props-item"
            v-if="
              selectedCellInfo.type === 'edge' &&
              (selectedCellInfo.data.label || selectedCellInfo.data.name)
            "
          >
            <span class="circuit-detail__props-label">名称</span>
            <span class="circuit-detail__props-value">{{
              selectedCellInfo.data.label || selectedCellInfo.data.name
            }}</span>
          </div>
          <div class="circuit-detail__props-item" v-if="selectedCellInfo.data.shape">
            <span class="circuit-detail__props-label">类型</span>
            <span class="circuit-detail__props-value">{{ selectedCellInfo.data.shape }}</span>
          </div>
          <div class="circuit-detail__props-item" v-if="selectedCellInfo.data.componentNumber">
            <span class="circuit-detail__props-label">元件编号</span>
            <span class="circuit-detail__props-value">{{
              selectedCellInfo.data.componentNumber
            }}</span>
          </div>
          <div class="circuit-detail__props-item" v-if="selectedCellInfo.data.pinNumber">
            <span class="circuit-detail__props-label">引脚编号</span>
            <span class="circuit-detail__props-value">{{ selectedCellInfo.data.pinNumber }}</span>
          </div>
          <div class="circuit-detail__props-item" v-if="selectedCellInfo.data.position">
            <span class="circuit-detail__props-label">位置</span>
            <span class="circuit-detail__props-value"
              >({{ Math.round(selectedCellInfo.data.position.x) }},
              {{ Math.round(selectedCellInfo.data.position.y) }})</span
            >
          </div>
          <div
            class="circuit-detail__props-item"
            v-if="selectedCellInfo.data.source && selectedCellInfo.type === 'edge'"
          >
            <span class="circuit-detail__props-label">起点</span>
            <span class="circuit-detail__props-value">{{
              typeof selectedCellInfo.data.source === 'string'
                ? selectedCellInfo.data.source
                : selectedCellInfo.data.source.cell
            }}</span>
          </div>
          <div
            class="circuit-detail__props-item"
            v-if="selectedCellInfo.data.target && selectedCellInfo.type === 'edge'"
          >
            <span class="circuit-detail__props-label">终点</span>
            <span class="circuit-detail__props-value">{{
              typeof selectedCellInfo.data.target === 'string'
                ? selectedCellInfo.data.target
                : selectedCellInfo.data.target.cell
            }}</span>
          </div>
          <div class="circuit-detail__props-item" v-if="selectedCellInfo.data.wireNumber">
            <span class="circuit-detail__props-label">线号</span>
            <span class="circuit-detail__props-value">{{ selectedCellInfo.data.wireNumber }}</span>
          </div>
        </div>
      </div>

      <!-- 右侧节点面板：未选中时显示 -->
      <div v-else class="circuit-detail__palette">
        <div class="circuit-detail__palette-header">添加节点</div>
        <div class="circuit-detail__palette-list">
          <template v-for="group in nodePalette" :key="group.category">
            <div class="circuit-detail__palette-category">{{ group.category }}</div>
            <div
              v-for="item in group.items"
              :key="item.shape"
              class="circuit-detail__palette-item"
              :class="{
                'is-dragging': draggingPaletteItem?.shape === item.shape,
                'is-armed': armedPaletteItem?.shape === item.shape,
              }"
              role="button"
              tabindex="0"
              :aria-label="`添加${item.label}`"
              :aria-pressed="armedPaletteItem?.shape === item.shape"
              @pointerdown="onPalettePointerDown(item, $event)"
              @pointermove="onPalettePointerMove"
              @pointerup="onPalettePointerUp"
              @pointercancel="onPalettePointerCancel"
              @keydown="onPaletteKeydown(item, $event)"
            >
              <div
                class="circuit-detail__palette-icon"
                :style="{ ...paletteIconStyle(item), background: item.color + '14', color: item.color }"
              >
                <!-- 预览 = 画布同款节点组件（mock node 渲染），所见即所放；
                     绞接点是原生 X6 circle、无 Vue 组件，画色点 -->
                <div
                  v-if="item.preview"
                  class="circuit-detail__palette-preview"
                  :style="palettePreviewStyle(item)"
                >
                  <component :is="item.preview.component" v-bind="item.preview.props" />
                </div>
                <span
                  v-else
                  class="circuit-detail__palette-dot"
                  :style="{ background: item.color }"
                />
              </div>
              <span class="circuit-detail__palette-label">{{ item.label }}</span>
            </div>
          </template>
        </div>
        <div class="circuit-detail__palette-hint">
          <template v-if="armedPaletteItem">
            已选「{{ armedPaletteItem.label }}」· 点画布放置 / Esc 取消
          </template>
          <template v-else>拖到画布，或点选后再点画布</template>
        </div>
      </div>
    </div>

    <!-- 拖拽幽灵：跟随指针，给出即时可见的拖拽反馈 -->
    <Teleport to="body">
      <div
        v-if="draggingPaletteItem"
        ref="paletteGhostRef"
        class="circuit-detail__palette-ghost"
        aria-hidden="true"
      >
        <span
          class="circuit-detail__palette-ghost-dot"
          :style="{ background: draggingPaletteItem.color }"
        />
        {{ draggingPaletteItem.label }}
      </div>
    </Teleport>

    <!-- 右键上下文菜单 -->
    <Teleport to="body">
      <div
        v-if="contextMenu.visible"
        class="circuit-context-menu"
        :style="{ left: contextMenu.x + 'px', top: contextMenu.y + 'px' }"
      >
        <div
          v-if="contextMenu.mode === 'blank'"
          class="circuit-context-menu__item"
          @click="handleAddHarness"
        >
          <PlusOutlined />
          <span>添加电源</span>
        </div>
        <div v-else class="circuit-context-menu__item" @click="handleContextDelete">
          <DeleteOutlined />
          <span>删除</span>
        </div>
        <div
          v-if="contextMenu.mode === 'cell' && componentConvert.canConvert"
          class="circuit-context-menu__item"
          @click="handleConvertComponent"
        >
          <SwapOutlined />
          <span>{{ componentConvert.label }}</span>
        </div>
        <div
          v-if="contextMenu.mode === 'cell' && elementPlugRotate.canRotate"
          class="circuit-context-menu__item"
          @click="handleRotateElementPlug"
        >
          <RotateRightOutlined />
          <span>调整朝向</span>
        </div>
      </div>
    </Teleport>

    <!-- 拆分：切图与落库全在后端，这里只负责规则录入与预览确认 -->
    <CircuitSplitModal
      v-if="diagramIdParam !== undefined && projectIdParam !== undefined"
      v-model:open="splitOpen"
      :diagram-id="diagramIdParam"
      :project-id="projectIdParam"
      :source-name="diagramName"
      @split-done="handleSplitDone"
    />

    <!-- 离开前确认：站内跳走时有未保存修改 → 保存并离开 / 不保存离开 / 取消 -->
    <Modal
      v-model:open="leaveModalOpen"
      title="有未保存的修改"
      :closable="false"
      :mask-closable="false"
      @cancel="cancelLeave"
    >
      <p>当前电路图有未保存的修改，离开前是否保存？</p>
      <template #footer>
        <Button type="primary" :loading="saving" @click="confirmLeaveAndSave">保存并离开</Button>
        <Button danger :disabled="saving" @click="confirmLeaveWithoutSave">不保存离开</Button>
        <Button :disabled="saving" @click="cancelLeave">取消</Button>
      </template>
    </Modal>
  </div>
</template>

<style scoped>
.circuit-detail {
  display: flex;
  flex-direction: column;
  /* 骨架已把顶栏/页脚占掉、滚动交给内容区，这里铺满可用高度即可，
     不再用 100vh 减去一串固定值（那样会少算或多算，留下空白或双滚动条） */
  height: 100%;
  min-height: 400px;
  background: var(--vc-bg-page);
  border-radius: 6px;
  overflow: hidden;
  border: 1px solid var(--vc-border);
}

.circuit-detail--fullscreen {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 1000;
  border-radius: 0;
  height: 100vh;
}

/* 工具栏 */
.circuit-detail__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 12px;
  border-bottom: 1px solid var(--vc-navy-border);
  background: linear-gradient(180deg, var(--vc-navy-2) 0%, var(--vc-navy) 100%);
  color: var(--vc-on-navy);
  flex-shrink: 0;
  gap: 8px;
}

.circuit-detail__toolbar-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.circuit-detail__toolbar-left :deep(.ant-btn) {
  color: var(--vc-on-navy-muted);
  border-color: var(--vc-navy-border);
  background: transparent;
}

.circuit-detail__toolbar-left :deep(.ant-btn:hover) {
  color: var(--vc-on-navy);
  border-color: #60a5fa;
  background: rgba(255, 255, 255, 0.08);
}

.circuit-detail__toolbar-right {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.circuit-detail__toolbar-right :deep(.ant-btn) {
  color: var(--vc-on-navy-muted);
  background: transparent;
}

.circuit-detail__toolbar-right :deep(.ant-btn:hover) {
  color: var(--vc-on-navy);
  background: rgba(255, 255, 255, 0.1);
}

.circuit-detail__toolbar-right :deep(.ant-tooltip) {
  color: var(--vc-text);
}

/* ---------- 工具栏控件规范（P3） ----------
 * 1) 焦点可见：键盘用户必须能看到焦点环。工具栏是深底，用亮蓝 2px 外描边 +
 *    2px 内间隔，保证在 --vc-navy 与 hover 亮底上都看得见。
 * 2) 焦点环只走 :focus-visible（鼠标点击不出现），不干扰既有鼠标交互。
 * 3) 禁用态统一压一档透明度 + not-allowed，避免「看起来能点、点了没反应」。
 */
.circuit-detail__toolbar :deep(.ant-btn:focus-visible) {
  outline: 2px solid #60a5fa;
  outline-offset: 2px;
}

.circuit-detail__toolbar :deep(.ant-btn:disabled),
.circuit-detail__toolbar :deep(.ant-btn[disabled]) {
  opacity: 0.45;
  cursor: not-allowed;
}

/* 缩放控件组：给一个内嵌表面，让 +/-/适应/实际大小读起来是一个分段控件 */
.circuit-detail__zoom-group {
  display: flex;
  align-items: center;
  gap: 2px;
  padding: 1px 4px;
  border-radius: var(--vc-radius-sm);
  background: rgba(255, 255, 255, 0.06);
  box-shadow: inset 0 0 0 1px var(--vc-navy-border);
}

:root[data-vc-theme='dark'] .circuit-detail__zoom-group {
  background: rgba(255, 255, 255, 0.04);
}

/* 主题切换按钮：点亮时给一点主色光晕，让「当前是暗色」可感知 */
.circuit-detail__theme-toggle[aria-pressed='true'] {
  color: #fbbf24;
  text-shadow: 0 0 10px rgba(251, 191, 36, 0.45);
}

.circuit-detail__divider {
  width: 1px;
  height: 18px;
  background: var(--vc-navy-border);
  margin: 0 2px;
}

.circuit-detail__title {
  margin: 0;
  font-size: 14px;
  font-weight: 500;
  color: var(--vc-on-navy);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 300px;
  letter-spacing: 0.3px;
}

.circuit-detail__zoom-value {
  min-width: 42px;
  text-align: center;
  font-size: 11px;
  color: var(--vc-on-navy-muted);
  font-variant-numeric: tabular-nums;
  font-family: 'JetBrains Mono', 'SF Mono', Consolas, monospace;
}

/* 缩放控件组：surface 样式见上方「工具栏控件规范」段 */

/* 主体区域：画布 + 右侧面板 */
.circuit-detail__body {
  display: flex;
  flex: 1;
  min-height: 0;
}

/* 画布区域 */
.circuit-detail__canvas-wrapper {
  flex: 1;
  min-width: 0;
  min-height: 0;
  position: relative;
  background: var(--vc-bg-page);
  border-right: 1px solid var(--vc-border);
  /* 修复：右侧面板在调色板 150px ↔ 属性面板 190px 切换时，画布尺寸可能晚一拍，
     旧尺寸会比容器宽 ~40px，因画布容器是 position:relative（形成层叠上下文），
     而属性面板是 position:static，会被画布覆盖导致面板左侧文字被裁切。
     overflow:hidden 兜底裁切在容器内，配合子组件 syncSize() 在面板切换后同步尺寸。*/
  overflow: hidden;
}

.circuit-detail__canvas-wrapper :deep(.ant-spin-nested-loading),
.circuit-detail__canvas-wrapper :deep(.ant-spin-container) {
  height: 100%;
}

.circuit-detail__canvas {
  width: 100%;
  height: 100%;
}

/* 空状态 */
.circuit-detail__empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100%;
  color: var(--vc-text-muted);
  font-size: 13px;
  gap: 10px;
}

.circuit-detail__empty-icon {
  font-size: 42px;
  color: var(--vc-text-muted);
}

/* 右侧节点面板 */
.circuit-detail__palette {
  width: 150px;
  flex-shrink: 0;
  background: var(--vc-bg-panel);
  border-left: 1px solid var(--vc-border);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  /* 抬升层叠上下文，避免被画布容器内的扩展内容覆盖 */
  position: relative;
  z-index: 1;
}

.circuit-detail__palette-header {
  padding: 10px 14px 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-text-secondary);
  border-bottom: 1px solid var(--vc-border);
  text-transform: uppercase;
  letter-spacing: 0.5px;
}

.circuit-detail__palette-category {
  padding: 10px 6px 4px;
  font-size: 11px;
  font-weight: 600;
  color: var(--vc-text-muted);
  border-bottom: 1px dashed var(--vc-border);
  margin-bottom: 2px;
}

.circuit-detail__palette-category:first-child {
  padding-top: 2px;
}

.circuit-detail__palette-list {
  flex: 1;
  padding: 8px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  overflow-y: auto;
}

.circuit-detail__palette-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 6px;
  border: 1px solid var(--vc-border);
  cursor: grab;
  transition: all 0.15s ease;
  user-select: none;
  background: var(--vc-bg-panel-2);
  /* 触屏：纵向手势留给列表滚动，横向（拖往左侧画布）由指针事件接管。
     必须覆盖掉 antd 重置样式给 [role=button] 设的 `manipulation`：
     否则横向拖拽会被浏览器当成平移/缩放抢走，手势直接 pointercancel。 */
  touch-action: pan-y;
}

.circuit-detail__palette-item:hover {
  border-color: var(--vc-primary);
  background: var(--vc-primary-soft);
  box-shadow: 0 1px 6px rgba(59, 130, 246, 0.2);
}

.circuit-detail__palette-item:active {
  cursor: grabbing;
  border-color: var(--vc-primary-strong);
  background: var(--vc-primary-soft);
}

/* 键盘可达：焦点态必须可见（WCAG 2.4.7） */
.circuit-detail__palette-item:focus-visible {
  outline: 2px solid var(--vc-primary);
  outline-offset: 1px;
}

/* 拖拽中的源项：淡出 + 保持抓取手势 */
.circuit-detail__palette-item.is-dragging {
  opacity: 0.45;
  cursor: grabbing;
}

/* 点选待放置：持续可见的状态，避免「点了没反应」的错觉 */
.circuit-detail__palette-item.is-armed {
  border-color: var(--vc-primary-strong);
  background: var(--vc-primary-soft);
  box-shadow: inset 0 0 0 1px var(--vc-primary-strong);
}

/* 拖拽期间禁用文本选中，避免整页被蓝框选中 */
body.vc-palette-dragging {
  cursor: grabbing;
  user-select: none;
}

/* 指针进入画布：高亮可放置区域 */
.circuit-detail__canvas-wrapper.is-drop-target {
  box-shadow: inset 0 0 0 2px var(--vc-primary);
}

.circuit-detail__canvas-wrapper.is-armed {
  cursor: crosshair;
}

/* 拖拽幽灵：Teleport 到 body + 固定定位，跟随指针位移由 transform 直写 */
.circuit-detail__palette-ghost {
  position: fixed;
  left: 0;
  top: 0;
  z-index: 3000;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  border-radius: 6px;
  font-size: 12px;
  color: var(--vc-text);
  background: var(--vc-bg-panel);
  border: 1px solid var(--vc-primary);
  box-shadow: 0 6px 18px rgba(15, 23, 42, 0.2);
  pointer-events: none;
  white-space: nowrap;
}

.circuit-detail__palette-ghost-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.circuit-detail__palette-icon {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  overflow: hidden;
  /* 预览是绝对定位居中的，必须有定位上下文 */
  position: relative;
}

/* 真组件预览：按节点真实尺寸渲染后 transform 缩放。
   绝对定位（left/top 50% + translate(-50%,-50%)）保证**不参与 flex 布局** ——
   预览的真实宽高（如至CAN 102×13）若参与布局会撑开 36px 图标框、把右侧条目文案挤出调色板。
   pointer-events:none 让指针事件全部归调色板项（拖拽/点选放置），组件内部不拦截 */
.circuit-detail__palette-preview {
  position: absolute;
  flex-shrink: 0;
  pointer-events: none;
  transform-origin: center;
}

/* 原生形状（绞接点圆）的预览色点 */
.circuit-detail__palette-dot {
  width: 14px;
  height: 14px;
  border-radius: 50%;
}

.circuit-detail__palette-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--vc-text);
  /* 调色板只有 150px 宽，长文案（如「至CAN系统原理图」）单行必然溢出。
     允许两行 + 末行省略号：信息不丢，也比把图标框挤没更好（图标框被挤会导致预览被裁） */
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  overflow: hidden;
  /* 默认断行：CJK 之间可断、拉丁词（CAN/LIN）保持完整，不出现「至CA / N系」这种劈词 */
  line-height: 1.25;
  min-width: 0;
  flex: 1;
}

.circuit-detail__palette-hint {
  padding: 8px 16px 12px;
  font-size: 11px;
  color: var(--vc-text-muted);
  text-align: center;
  border-top: 1px solid var(--vc-border);
}

/* 属性面板 */
.circuit-detail__props-panel {
  width: 190px;
  flex-shrink: 0;
  background: var(--vc-bg-panel);
  border-left: 1px solid var(--vc-border);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  /* 抬升层叠上下文，避免被画布覆盖造成左侧文字被裁切 */
  position: relative;
  z-index: 1;
}

.circuit-detail__props-header {
  padding: 10px 14px 8px;
  border-bottom: 1px solid var(--vc-border);
  background: var(--vc-bg-panel-2);
}

.circuit-detail__props-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-text);
  display: flex;
  align-items: center;
  gap: 6px;
}

.circuit-detail__props-body {
  flex: 1;
  min-width: 0;
  padding: 8px 12px;
  /* overflow-y:auto 会让 overflow-x 自动算成 auto，连接桩行（44+Input+按钮）
     在窄容器里可能让 Input 撑出横向滚动，出现聚焦输入框时整体左偏的裁切。
     显式 overflow-x:hidden 关闭横向滚动，配合下面的 flex 输入框规则正确收缩。*/
  overflow-x: hidden;
  overflow-y: auto;
}

.circuit-detail__props-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 6px 0;
  border-bottom: 1px solid var(--vc-border);
  min-width: 0;
}

.circuit-detail__props-item:last-child {
  border-bottom: none;
}

.circuit-detail__props-label {
  font-size: 11px;
  color: var(--vc-text-secondary);
}

.circuit-detail__props-value {
  font-size: 12px;
  color: var(--vc-text);
  word-break: break-all;
  font-family: 'JetBrains Mono', 'SF Mono', Consolas, monospace;
}

/* 连接桩 ID 编辑列表 */
.circuit-detail__port-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.circuit-detail__port-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

/* antd-vue 的 .ant-input 本身有 display:inline-block + width:100% + min-width:0，
   但作为 flex 项时仍需 min-width:0 才能在 190px 宽面板里正确收缩；
   用 :deep 跨过组件样式作用域命中子组件渲染出的 <input>。*/
.circuit-detail__port-row :deep(.ant-input) {
  flex: 1 1 auto;
  min-width: 0;
  width: auto;
}

.circuit-detail__port-group {
  flex-shrink: 0;
  width: 44px;
  font-size: 11px;
  color: var(--vc-text-secondary);
  font-family: 'JetBrains Mono', 'SF Mono', Consolas, monospace;
}

.circuit-detail__port-remove {
  flex-shrink: 0;
  padding: 0 4px;
}

/* 电源节点「线束明细」：一行 = 序号 + 线号 + 左桩 ID + 右桩 ID。
   面板只有 190px，三列必须能一起缩，所以统一 min-width:0 + flex 比例分配。 */
.circuit-detail__power-head,
.circuit-detail__power-row {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.circuit-detail__power-head {
  margin-bottom: 4px;
  font-size: 10px;
  color: var(--vc-text-secondary);
}

.circuit-detail__power-head-index {
  flex-shrink: 0;
  width: 14px;
  text-align: right;
}

/* 表头与数据行共用同一套宽度比例，保证「线号 / 左桩 / 右桩」上下对齐 */
.circuit-detail__power-head-no,
.circuit-detail__power-no {
  flex: 1.15 1 0;
  min-width: 0;
}

.circuit-detail__power-head-port,
.circuit-detail__power-port {
  flex: 1 1 0;
  min-width: 0;
}

.circuit-detail__power-grid {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.circuit-detail__power-row :deep(.ant-input) {
  width: auto;
  min-width: 0;
  padding-inline: 5px;
}

/* 连接桩 ID 比线号长一点（用户可能改成自定义名），字号收一档换显示宽度 */
.circuit-detail__power-port :deep(input) {
  font-size: 11px;
  font-family: 'JetBrains Mono', 'SF Mono', Consolas, monospace;
}

.circuit-detail__power-label-index {
  flex-shrink: 0;
  width: 14px;
  text-align: right;
  font-size: 11px;
  color: var(--vc-text-secondary);
  font-family: 'JetBrains Mono', 'SF Mono', Consolas, monospace;
}

/* 导线颜色：色块 + 线色下拉 + 自定义取色器（190px 面板内一行放下） */
.circuit-detail__color-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.circuit-detail__color-swatch {
  flex-shrink: 0;
  width: 12px;
  height: 12px;
  border: 1px solid var(--vc-border);
  border-radius: 3px;
}

/* 内层色为空（单色线）：白底 + 斜线，明确表示「没有这一层」 */
.circuit-detail__color-swatch.is-empty {
  background-image: linear-gradient(
    135deg,
    transparent 45%,
    var(--vc-text-muted) 45%,
    var(--vc-text-muted) 55%,
    transparent 55%
  );
}

/* 同连接桩输入框：作为 flex 项需要 min-width:0 才能在 190px 面板里正确收缩 */
.circuit-detail__color-select {
  flex: 1 1 auto;
  min-width: 0;
}

.circuit-detail__color-option {
  display: flex;
  align-items: center;
  gap: 6px;
}

.circuit-detail__color-code {
  color: var(--vc-text-muted);
  font-family: 'JetBrains Mono', 'SF Mono', Consolas, monospace;
  font-size: 11px;
}

/* 原生取色器：去掉默认内边距与边框，做成一个小色块按钮 */
.circuit-detail__color-input {
  flex-shrink: 0;
  width: 22px;
  height: 22px;
  padding: 0;
  border: 1px solid var(--vc-border);
  border-radius: 3px;
  background: transparent;
  cursor: pointer;
}

.circuit-detail__color-input::-webkit-color-swatch-wrapper {
  padding: 1px;
}

.circuit-detail__color-input::-webkit-color-swatch {
  border: none;
  border-radius: 2px;
}

.circuit-detail__port-empty {
  font-size: 11px;
  color: var(--vc-text-muted);
  padding: 4px 0;
}

.circuit-detail__port-add {
  margin-top: 8px;
}

/* 响应式 */
@media (max-width: 768px) {
  .circuit-detail__title {
    max-width: 150px;
    font-size: 14px;
  }

  .circuit-detail__toolbar {
    padding: 6px 12px;
  }

  .circuit-detail__palette {
    width: 130px;
  }

  .circuit-detail__palette-item {
    padding: 8px 10px;
  }
}

/* 右键上下文菜单 */
.circuit-context-menu {
  position: fixed;
  z-index: 2000;
  background: var(--vc-bg-elevated);
  border-radius: 6px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.5);
  padding: 4px;
  min-width: 110px;
  border: 1px solid var(--vc-border);
}

.circuit-context-menu__item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border-radius: 4px;
  font-size: 12px;
  color: var(--vc-text);
  cursor: pointer;
  transition: background 0.12s;
}

.circuit-context-menu__item:hover {
  background: var(--vc-bg-hover);
}

.circuit-context-menu__item .anticon {
  font-size: 13px;
  color: #ef4444;
}
</style>
