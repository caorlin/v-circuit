<template>
  <div class="circuit-viewer">
    <div ref="containerRef" class="circuit-viewer__canvas" />
    <!-- 线束整束缩放框：线束是 N 条独立导线（不是节点），X6 不会为它们出缩放手柄，
         这里自绘一套（四角等比 + 左右只加长），与节点缩放同一坐标系（画布容器内 px） -->
    <div
      v-if="harnessFrameRect"
      class="vc-harness-frame"
      :style="{
        left: `${harnessFrameRect.left}px`,
        top: `${harnessFrameRect.top}px`,
        width: `${harnessFrameRect.width}px`,
        height: `${harnessFrameRect.height}px`,
      }"
    >
      <span
        v-for="dir in HARNESS_RESIZE_DIRS"
        :key="dir"
        class="vc-harness-frame__handle"
        :class="`is-${dir}`"
        :title="dir === 'left' || dir === 'right' ? '只加长' : '等比缩放'"
        @pointerdown="onHarnessHandleDown($event, dir)"
      />
    </div>
    <!-- 拖拽期导线对齐辅助：拖动节点时，相连导线若没对齐（松手会拐弯），只画两条辅助线 ——
         「间隙线」（当前锚点 → 理想对齐位置）与「理想走线」（对齐后这条线会走的路）。
         不显示偏移读数与「是否直线」的状态文字：对齐时不给任何浮层，看不到辅助线即已共线。
         纯交互浮层 —— 不写 cell 数据、不进保存 JSON、不参与导出；
         坐标是画布容器内 px，与 X6 手柄同一坐标系。 -->
    <svg v-if="straightGuides.length" class="vc-straight-guide">
      <g v-for="guide in straightGuides" :key="guide.edgeId" :data-edge-id="guide.edgeId">
        <!-- 间隙线：拖动端锚点 → 理想对齐位置 -->
        <line
          class="vc-sg__gap"
          :x1="guide.from.x"
          :y1="guide.from.y"
          :x2="guide.gapTo.x"
          :y2="guide.gapTo.y"
        />
        <!-- 理想走线：对齐后这条导线会走的路 -->
        <line
          class="vc-sg__ideal"
          :x1="guide.gapTo.x"
          :y1="guide.gapTo.y"
          :x2="guide.to.x"
          :y2="guide.to.y"
        />
      </g>
    </svg>
    <div v-if="errorMessage" class="circuit-viewer__error">{{ errorMessage }}</div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Graph, History, Point, Selection, type Edge, type Node, type TerminalData } from '@antv/x6'
import { transformCircuitData, type CircuitEdge, type CircuitNode } from '@/utils/circuit-loader'
import { parseJsonPreservingIds } from '@/utils/json'
import { shortenColorLabel } from '@/utils/color-label'
import { registerVueNodes } from '@/components/nodes/register'
import { convertComponentShape as convertComponentShapeCore } from '@/components/nodes/convertComponentShape'
import {
  ELEMENT_PLUG_BASE_GROUP,
  ELEMENT_PLUG_LEAD_GROUP,
  ELEMENT_PLUG_ORIENTATION_CYCLE,
  elementPlugFrame,
  elementPlugOrientationOf,
} from '@/components/nodes/elementPlugSymbol'
import {
  MODULE_PLUG_EDGE_PADDING,
  MODULE_PLUG_HEIGHT,
  MODULE_PLUG_PORT_GROUPS,
  isModulePlugShape,
  registerModulePlugPortLayouts,
} from '@/components/nodes/modulePlugPorts'
import {
  RELAY_PIN_ANCHORS,
  RELAY_PIN_ORDER,
  RELAY_PINS_BY_SIDE,
  RELAY_PORT_GROUP_NAME,
  buildRelayPortItems,
  createRelayPortGroup,
} from '@/components/nodes/relayPorts'
import {
  HARNESS_DEFAULT_LABELS,
  HARNESS_PORT_GROUP_NAME,
  HARNESS_ROW_H,
  HARNESS_WIDTH,
  buildHarnessPortItems,
  createHarnessPortGroup,
  harnessAnchor,
  harnessHeight,
} from '@/components/nodes/harnessPorts'
import { DagreLayout } from '@antv/layout'
import { registerStraighteningRouter, routerForEdge } from '@/utils/edge-router'
import { useHarness } from './viewer/useHarness'
import { useStraightGuides } from './viewer/useStraightGuides'
import { useNodeResize } from './viewer/useNodeResize'
import { useModulePlugResize } from './viewer/useModulePlugResize'
import { useDualColor } from './viewer/useDualColor'
import { useWireAttach } from './viewer/useWireAttach'
import { resolveWireWidths } from '@/stores/nodeTheme'

/** 电路图数据：JSON 字符串或已解析对象（请求层会递归解析嵌套 JSON 字符串） */
const props = defineProps<{ circuitJson?: string | Record<string, any> | any[] }>()

const emit = defineEmits<{
  (e: 'cell-click', info: { type: 'node' | 'edge'; data: Record<string, any> }): void
  (e: 'blank-click'): void
  /** 右键拖动开始平移画布（父组件据此收起右键菜单） */
  (e: 'right-pan'): void
  /** 画布缩放比例变化（0.2 ~ 3），供父组件同步缩放百分比显示 */
  (e: 'scale-change', scale: number): void
}>()

const containerRef = ref<HTMLDivElement>()
const errorMessage = ref('')
let graph: Graph | null = null
let nodesRegistered = false
/** 框选插件实例（空格临时禁用框选，把左键拖让给平移） */
let selectionPlugin: Selection | null = null
/** 是否按住空格（空格 + 左键拖 = 平移画布） */
let spacePressed = false
let spaceKeyReady = false
/** 右键拖动平移的跟踪（用于抑制「按下右键→拖动」时弹出的右键菜单） */
let rightDragStart: { x: number; y: number } | null = null
let rightDragPanned = false
let rightDragReady = false
/** 本次右键拖动结束后的抑制窗口：Windows/Chrome 在 mouseup 之后才派发 contextmenu */
let suppressContextMenuUntil = 0
let nativeGestureReady = false
/** 「拖动期间禁选」监听的解绑函数（window 上的监听需显式摘除，容器 DOM 销毁不会带走它们） */
let releaseDragSelect: (() => void) | null = null

/**
 * 连线上颜色标注的**原文**：Edge → 各 label 的原始文本。
 * 画布上展示的是缩写字（绿色 → 绿），保存时需用原文回填，
 * 故单独存一份；用 WeakMap 而非 cell data，避免混进 toJSON 结果。
 */
let rawLabelTexts = new WeakMap<object, string[]>()

/**
 * 容器尺寸观察者。X6 的 autoResize 已关闭（规避 dispose 后 d3-timer 残留回调），
 * 若不同步尺寸，画布会停留在创建瞬间的大小、小于实际容器，导致右侧/底部出现
 * 无法缩放与平移的「死区」。这里自建 ResizeObserver 在组件存活期内显式同步。
 */
let resizeObserver: ResizeObserver | null = null
/** 已同步过的画布尺寸，避免 ResizeObserver 高频回调重复 resize */
let syncedSize = { width: 0, height: 0 }
/** 用户是否手动缩放过：手动后容器尺寸变化不再自动 zoomToFit，避免打断用户 */
let userZoomed = false
/** 标记程序化缩放，避免 zoomToFit 触发的 scale 事件被误判为手动缩放 */
let programmaticScale = false

// —— 域 composable（自本文件拆出，行为不变；graph 以 getter 注入）——
const {
  harnessFrameRect,
  HARNESS_RESIZE_DIRS,
  isHarnessEdge,
  harnessSiblings,
  selectHarnessGroup,
  focusHarnessGroup,
  beginHarnessDrag,
  syncHarnessDrag,
  endHarnessDrag,
  showHarnessFrame,
  refreshHarnessFrame,
  scheduleHarnessFrame,
  onHarnessHandleDown,
  attachHarnessEditor,
} = useHarness(() => graph, emit)
const {
  parseWireLabel,
  buildWireLabel,
  isDualSubEdge,
  isSameDualPair,
  retargetAttachToPairMain,
  indexDualPairs,
  syncDualSubFrom,
  applyStandardWireWidths,
  getWireColorInfo,
  updateWireColors,
  dualCounterpartOf,
  dualMainEdgeOf,
  unindexDual,
} = useDualColor(() => graph, {
  syncEdgeEndTools: (edge) => syncEdgeEndTools(edge),
  isSerialLinkEdge,
  serialLinkColor: () => COLOR_SERIAL_LINK,
  getRawLabelTexts: () => rawLabelTexts,
})
const { straightGuides, updateStraightGuides, clearStraightGuides } = useStraightGuides(
  () => graph,
  isDualSubEdge,
)
const {
  isAspectLockedShape,
  isHybridShape,
  isHorizontalOnlyShape,
  lockedHeight,
  createTransformPlugin,
  disposeTransformPlugin,
  clearResizeWidgets,
  clearResizeSession,
  startResizeSession,
  applyHybridResize,
  markResizeWidget,
  onResizeHandleMouseDown,
} = useNodeResize(() => graph)
// 模块框 mini 插头：左右放大时把非拖拽边的插头钉在原地（不跟着框走）
const {
  captureOnHandleDown: onModulePlugResizeDown,
  pinOnResizing: pinModulePlugsOnResizing,
  clearPin: clearModulePlugResizePin,
} = useModulePlugResize(() => graph)
const {
  registerHarnessAttachAnchor,
  setupHarnessAttachTracking,
  syncEdgeEndTools,
  releasePinnedVertices,
  releaseNodePinnedVertices,
  isPointerDown,
  getDraggingPinnedEdge,
} = useWireAttach(() => graph, {
  clearStraightGuides,
  retargetAttachToPairMain: (edge, type) => retargetAttachToPairMain(edge, type),
  isDualSubEdge,
})

const MIN_SCALE = 0.2
const MAX_SCALE = 3
const ZOOM_STEP = 0.2

/**
 * 低缩放分级降噪阈值（画布缩放比例，P0 抗缩放阅读）：
 * 小字缩到屏幕上不可读时先隐掉，放大自动恢复，避免 fitContent 后满屏糊字。
 * - 端口针脚号/定义 9px：缩到 0.45 以下屏幕仅 ~4px，属「不可读噪声」；
 * - 绞接点编号 9px：更低阈值（0.3）才隐，它比端口字更靠近结构主干。
 * 节点名 / 线色标注 / 线束线号不隐——它们是任何缩放下的主信息。
 */
const DECLUTTER_HIDE_PORTS_BELOW = 0.45
const DECLUTTER_HIDE_SPLICE_BELOW = 0.3

/** 按当前缩放切换容器降噪样式类（幂等，只在跨越阈值时改 DOM） */
function syncZoomDeclutter(scale: number) {
  const el = containerRef.value
  if (!el) {
    return
  }
  el.classList.toggle('is-zoom-low', scale < DECLUTTER_HIDE_PORTS_BELOW)
  el.classList.toggle('is-zoom-tiny', scale < DECLUTTER_HIDE_SPLICE_BELOW)
}

/**
 * 连线吸附半径的「屏幕像素」目标值。
 * X6 的 `connecting.snap.radius` 是**图坐标**单位，而画布会随内容缩放（fitContent / 滚轮）：
 * 大图上缩到 30% 时，20 图单位在屏幕上只剩 6px，细导线（1.4px）几乎点不中——
 * 这正是「节点连不到导线上」的常见原因。故按 1/scale 反算，使屏幕上恒为约 20px。
 */
const SNAP_RADIUS_SCREEN = 20

/** 各节点形状的默认尺寸（与 register.ts 注册尺寸保持一致；按《节点高度和宽度》mm × 4 单位/mm） */
const SHAPE_SIZES: Record<string, { width: number; height: number }> = {
  'circuit-component': { width: 140, height: 100 },
  'circuit-component-incomplete': { width: 140, height: 100 },
  'fuse_box': { width: 200, height: 104 },
  // 保险丝：外壳比例取自《电器符号.ai》（14.2×22.7pt → 20×32），文件口径 5×8mm × 4
  'fuse_5a': { width: 20, height: 32 },
  'fuse_7_5a': { width: 20, height: 32 },
  'fuse_10a': { width: 20, height: 32 },
  'fuse_15a': { width: 20, height: 32 },
  'fuse_20a': { width: 20, height: 32 },
  'fuse_25a': { width: 20, height: 32 },
  'fuse_30a': { width: 20, height: 32 },
  'fuse_40a': { width: 20, height: 32 },
  'fuse_large': { width: 20, height: 32 },
  'circuit-terminal': { width: 11.12, height: 27.912 },
  'circuit-power': { width: HARNESS_WIDTH, height: harnessHeight(HARNESS_DEFAULT_LABELS.length) },
  'circuit-ground': { width: 19.476, height: 6.068 },
  'circuit-twisted': { width: 120, height: 28 },
  'circuit-relay': { width: 221.66, height: 77.52 },
  circle: { width: 8, height: 8 },
}

/**
 * 线束线号标注的横向让位量（局部单位）。
 *
 * 线号是「右对齐贴在横线起点」（`textAnchor: end` + `distance: 0`），而端点手柄是个
 * 半径 5 的圆点、圆心正好也在起点上 —— 不让位的话最后一个字会被圆点压住
 * （用户反馈的「文字被遮挡」）。手柄半径 5，再留 2 单位间隙，故向左让 7。
 */
const HARNESS_LABEL_DX = -7

/**
 * 线束连接桩可拖动：按住桩位（左右两端的圆点）上下拖动，
 * 该行「横线 + 左右两个桩」一起移动——于是连接桩位置可由用户调整，
 * 线与桩始终对齐；挂在这些桩上的外部导线会自动跟随端口移动。
 */
let harnessPortDrag: { nodeId: string; rowIndex: number } | null = null

/**
 * 空格 + 左键拖 = 平移画布。
 *
 * X6 的平移修饰键是插件级开关（`panning.modifiers`），而且 Selection 的
 * `allowRubberband()` 只识别 ctrl / shift / alt / meta，认不出空格：一旦把平移配置成
 * 「空格 + 左键」，框选也会跟着被判定为可触发，于是变成「一边平移一边拉选框」。
 * 所以这里自己接管：按住空格时临时关掉框选，空白处按下左键直接把事件转交给 X6 的平移管理器。
 */
function setupSpacePanning() {
  if (!graph || spaceKeyReady) return
  spaceKeyReady = true

  const setSpace = (pressed: boolean) => {
    spacePressed = pressed
    const selection = selectionPlugin as any
    if (pressed) selection?.disableRubberband?.()
    else selection?.enableRubberband?.()
  }
  window.addEventListener('keydown', (e) => {
    if (e.code === 'Space' || e.key === ' ') setSpace(true)
  })
  window.addEventListener('keyup', (e) => {
    if (e.code === 'Space' || e.key === ' ') setSpace(false)
  })
  // 切窗口/失焦时清掉状态，避免「空格卡住」导致框选失效
  window.addEventListener('blur', () => setSpace(false))

  graph.on('blank:mousedown', ({ e }: any) => {
    if (!spacePressed || e?.button !== 0) return
    // startPanning 在 X6 里是 protected：这里要把「空格 + 左键」转交给平移管理器，故放开类型
    ;(graph as any)?.panning?.startPanning(e)
  })
}

/**
 * 右键拖动平移画布的跟踪。
 *
 * 平移本身由 X6 的 `panning.eventTypes` 里的 `rightMouseDown` 负责（对节点、导线、空白一律生效）；
 * 但右键**单击**还要保留原有的上下文菜单，所以这里自己区分「按下后就拖了」与「原地点一下」：
 * 拖动超过 4px 记为平移，并在右键松开后留一个短窗口抑制紧随其后的 contextmenu。
 */
function setupRightDragPanTracking() {
  if (!graph || rightDragReady) return
  rightDragReady = true
  const container = graph.container

  container.addEventListener(
    'mousedown',
    (e) => {
      if (e.button !== 2) return
      rightDragStart = { x: e.clientX, y: e.clientY }
      rightDragPanned = false
    },
    true,
  )
  window.addEventListener(
    'mousemove',
    (e) => {
      if (!rightDragStart) return
      const moved = Math.hypot(e.clientX - rightDragStart.x, e.clientY - rightDragStart.y)
      if (moved <= 4 || rightDragPanned) return
      // 真的开始拖了：通知父组件收起可能已经弹出的右键菜单
      rightDragPanned = true
      emit('right-pan')
    },
    true,
  )
  window.addEventListener(
    'mouseup',
    (e) => {
      if (e.button !== 2) return
      rightDragStart = null
      if (rightDragPanned) {
        suppressContextMenuUntil = performance.now() + 600
      }
      rightDragPanned = false
    },
    true,
  )
}

/**
 * 父组件判断「这次右键是不是拖动平移」：是的话不要弹右键菜单。
 * 读取即消费（清除标记），避免误伤下一次真正的右键单击。
 */
function consumeRightPan(): boolean {
  if (performance.now() < suppressContextMenuUntil) {
    suppressContextMenuUntil = 0
    return true
  }
  return false
}

/**
 * 屏蔽浏览器自己的鼠标「手势」，避免与画布操作打架：
 *
 * - `contextmenu`：浏览器原生右键菜单一律不弹（应用自己的菜单走 X6 的 cell/blank:contextmenu 事件，
 *   不受影响）。右键拖动平移时若不拦，松开后浏览器仍会弹出它自己的菜单 —— 就是「触发了浏览器手势」；
 * - `dragstart`：拖节点、拖导线时不要出现浏览器原生的拖影；
 * - 中键 `mousedown`：阻止 Chrome / Edge 的「自动滚动」小圆圈手势（中键拖我们用来平移画布）。
 *
 * 文本选中不再全局禁止（那会连正常复制都挡掉）：只在「从 X6 图元上按下开始拖动」期间给容器加
 * `is-dragging` 类（见样式），拖动过程中鼠标划过 SVG 标签就不会再被拉起选择。
 *
 * 触屏 / 触控板手势（双指滑动前进后退等）由容器 CSS 的 `touch-action: none` +
 * `overscroll-behavior: none` 兜住。
 */
function suppressNativeGestures() {
  if (!graph || nativeGestureReady) return
  nativeGestureReady = true
  const container = graph.container
  const g = graph
  const prevent = (e: Event) => e.preventDefault()
  container.addEventListener('contextmenu', prevent, true)
  container.addEventListener('dragstart', prevent, true)
  container.addEventListener(
    'mousedown',
    (e) => {
      // 中键：阻止 Chrome / Edge 的「自动滚动」小圆圈手势
      // 右键：阻止默认动作，并让浏览器知道这次右键按下已被页面接管
      //      （Edge 的「鼠标手势」是按住右键拖动触发的；这样能在能拦的层面上先拦一道）
      if (e.button === 1 || e.button === 2) e.preventDefault()
    },
    true,
  )
  // 右键按下时把指针捕获到画布容器上：拖动过程不交给浏览器做手势处理
  container.addEventListener(
    'pointerdown',
    (e: PointerEvent) => {
      if (e.button !== 2) return
      try {
        container.setPointerCapture?.(e.pointerId)
      } catch {
        /* 某些环境不支持指针捕获，忽略 */
      }
    },
    true,
  )
  // 拖动期间禁选：仅当这次按下落在 X6 图元（节点/导线及其标签）上才加类；
  // 从空白处或普通文字上按下仍可正常选中文本
  const target = (e: Event) => e.target as Element | null
  const onDragSelectStart = (e: Event) => {
    const el = target(e)
    container.classList.toggle('is-dragging', !!(el && g.findViewByElem?.(el)))
  }
  const endDragSelect = () => container.classList.remove('is-dragging')
  container.addEventListener('pointerdown', onDragSelectStart, true)
  window.addEventListener('pointerup', endDragSelect, true)
  window.addEventListener('pointercancel', endDragSelect, true)
  releaseDragSelect = () => {
    container.removeEventListener('pointerdown', onDragSelectStart, true)
    window.removeEventListener('pointerup', endDragSelect, true)
    window.removeEventListener('pointercancel', endDragSelect, true)
  }
}

/* ---------------- 模块框 mini 插头：沿节点边拖动摆位 ---------------- */

/**
 * 拖动中的模块框插头（`circuit-component` / `circuit-component-incomplete` / `fuse_box`
 * 的端口，即画在框边上的 mini 元件插头）。
 *
 * **手势分两段**：
 * - 按在插头**本体**上左键拖动 → 沿所在边滑动（本逻辑）；
 * - 按在插头**头部**（锚点一侧，导线接上去的位置）→ 仍是 X6 的拉线手势，不拦截
 *   （有导线时那里是蓝色端点手柄，拖手柄改端点）。
 *
 * 位置写成端口 `args` 的沿线坐标（上/下边写 x、左/右边写 y，`setPortProp` 的路径写法）；
 * 布局侧（`modulePlugPorts#modulePlugPortAnchor`）优先读它，重开图仍停在原处。
 * 锚点到框边的距离恒为插头总高，拖动只改沿线坐标，插头不会离开这条边。
 */
interface ModulePlugDrag {
  node: any
  portId: string
  group: 'top' | 'bottom' | 'left' | 'right'
  /** 与边垂直的固定坐标（top/bottom 的 y、left/right 的 x），拖动期间不变 */
  fixed: number
  /** 上一次写入的锚点：位置没变就不写，避免一次拖动散成一串无变化的撤销记录 */
  last: { x: number; y: number }
  moved: boolean
}

let modulePlugDrag: ModulePlugDrag | null = null

/** 插头头部保留给拉线手势的长度（画布单位；插头本体总高 16） */
const MODULE_PLUG_CONNECT_ZONE = 6
/** 命中判定在插头本体长度之外的容差（指针压在框边线上也算） */
const MODULE_PLUG_HIT_SLOP = 3

function modulePlugDirectionOf(group: string): ModulePlugDrag['group'] | null {
  return group === 'top' || group === 'bottom' || group === 'left' || group === 'right'
    ? group
    : null
}

/**
 * 解析「按在哪个插头上」并判断是否落在拖动区。
 * 端口 DOM 由 X6 渲染：`.x6-port-body` 带 `port` / `port-group`，外层 cell `<g data-cell-id>`。
 */
function resolveModulePlugDrag(event: MouseEvent): ModulePlugDrag | null {
  if (!graph) return null
  const portBody = (event.target as Element | null)?.closest?.('.x6-port-body')
  if (!portBody) return null
  const group = modulePlugDirectionOf(portBody.getAttribute('port-group') || '')
  const portId = portBody.getAttribute('port') || ''
  if (!group || !portId) return null
  const cellEl = portBody.closest('[data-cell-id]')
  const node = graph.getCellById(cellEl?.getAttribute('data-cell-id') || '') as any
  if (!node || node.isNode?.() !== true || !isModulePlugShape(node.shape)) return null

  const box = node.getBBox()
  const layout = (node.getPortsLayoutByGroup?.(group, box) || []).find(
    (item: any) => String(item.portId) === portId,
  )
  const anchor = layout?.portLayout?.position
  if (!anchor || !Number.isFinite(anchor.x) || !Number.isFinite(anchor.y)) return null

  // 指针离锚点「沿轴向框内」的距离：插头本体是 0..16，头部（≤6）留给 X6 拉线
  const local = graph.clientToLocal(event.clientX, event.clientY)
  const anchorAbs = { x: box.x + anchor.x, y: box.y + anchor.y }
  const vertical = group === 'top' || group === 'bottom'
  const along =
    group === 'top'
      ? local.y - anchorAbs.y
      : group === 'bottom'
        ? anchorAbs.y - local.y
        : group === 'left'
          ? local.x - anchorAbs.x
          : anchorAbs.x - local.x
  if (along <= MODULE_PLUG_CONNECT_ZONE) return null
  if (along > MODULE_PLUG_HEIGHT + MODULE_PLUG_HIT_SLOP) return null

  return {
    node,
    portId,
    group,
    fixed: vertical ? anchor.y : anchor.x,
    last: { x: anchor.x, y: anchor.y },
    moved: false,
  }
}

function onModulePlugDragDown(event: MouseEvent) {
  if (!graph || event.button !== 0) return
  // 带修饰键的手势维持原义（如 Ctrl 多选），不在这里抢
  if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
  const session = resolveModulePlugDrag(event)
  if (!session) return
  modulePlugDrag = session
  event.stopPropagation()
  event.preventDefault()
  window.addEventListener('mousemove', onModulePlugDragMove, true)
  window.addEventListener('mouseup', onModulePlugDragEnd, true)
}

function onModulePlugDragMove(event: MouseEvent) {
  if (!graph || !modulePlugDrag) return
  event.stopPropagation()
  event.preventDefault()
  const { node, portId, group, fixed } = modulePlugDrag
  const box = node.getBBox()
  const local = graph.clientToLocal(event.clientX, event.clientY)
  const vertical = group === 'top' || group === 'bottom'
  const clamp = (value: number, max: number) =>
    Math.min(
      Math.max(value, MODULE_PLUG_EDGE_PADDING),
      Math.max(MODULE_PLUG_EDGE_PADDING, max - MODULE_PLUG_EDGE_PADDING),
    )
  const anchor = vertical
    ? { x: Math.round(clamp(local.x - box.x, box.width)), y: fixed }
    : { x: fixed, y: Math.round(clamp(local.y - box.y, box.height)) }
  if (anchor.x === modulePlugDrag.last.x && anchor.y === modulePlugDrag.last.y) return
  if (!modulePlugDrag.moved) {
    modulePlugDrag.moved = true
    // 一次拖动 = 一条撤销记录（History 按 batch 合并）
    graph.startBatch('vc-module-plug-move')
  }
  modulePlugDrag.last = anchor
  releaseNodePinnedVertices(node)
  node.setPortProp(portId, 'args', anchor)
}

function onModulePlugDragEnd(event: MouseEvent) {
  window.removeEventListener('mousemove', onModulePlugDragMove, true)
  window.removeEventListener('mouseup', onModulePlugDragEnd, true)
  const session = modulePlugDrag
  modulePlugDrag = null
  if (session?.moved) graph?.stopBatch('vc-module-plug-move')
  if (session && !session.moved) {
    // 没拖动 = 普通点击：mousedown 已被拦截，这里补回「点节点 → 选中 + 属性面板」
    graph?.resetSelection(session.node)
    graph?.trigger('node:click', { node: session.node })
  }
  event.stopPropagation()
}

function setupModulePlugDrag() {
  if (!graph) return
  graph.container.addEventListener('mousedown', onModulePlugDragDown, true)
  // 缩放手柄按下即截屏各插头锚点，供 node:resizing 逐帧钉桩（缩放钉桩域）
  graph.container.addEventListener('mousedown', onModulePlugResizeDown, true)
}

function setupHarnessPortDrag() {
  if (!graph) return

  graph.on('node:mousedown', ({ e, node }: any) => {
    const portId = (e?.target as Element)?.getAttribute?.('port')
    if (!portId || node?.shape !== 'circuit-power') return
    const m = /^[LR](\d+)$/.exec(String(portId))
    if (!m) return
    harnessPortDrag = { nodeId: node.id, rowIndex: Number(m[1]) - 1 }
    e.stopPropagation?.()
  })

  graph.on('node:mousemove', ({ e, node }: any) => {
    if (!graph || !harnessPortDrag || node?.id !== harnessPortDrag.nodeId) return
    const local = graph.clientToLocal(e.clientX, e.clientY)
    const bbox = node.getBBox()
    const ratio = Math.min(1, Math.max(0, (local.y - bbox.y) / bbox.height))
    const pct = `${(ratio * 100).toFixed(2)}%`
    const rowIndex = harnessPortDrag.rowIndex

    node.setPortProp(`L${rowIndex + 1}`, 'args/y', pct)
    node.setPortProp(`R${rowIndex + 1}`, 'args/y', pct)

    // 同步该行横线（线束横线是自由点线段，不会自动跟随端口）
    const y = bbox.y + ratio * bbox.height
    for (const row of graph.getEdges()) {
      const d = row.getData?.() as any
      if (!d?.isHarness || Number(d.index) !== rowIndex) continue
      const s = row.getSource() as any
      const t = row.getTarget() as any
      if (s?.x == null || t?.x == null) continue
      const midY = (s.y + t.y) / 2
      if (Math.abs(midY - (bbox.y + bbox.height / 2)) > bbox.height / 2 + HARNESS_ROW_H) continue
      row.prop('source', { x: s.x, y })
      row.prop('target', { x: t.x, y })
    }
    e.preventDefault?.()
  })

  graph.on('node:mouseup', () => {
    harnessPortDrag = null
  })
}

/**
 * 端口标记结构：圆点 + 两个文本
 * - label：连接桩编号（pinNo），绘制在节点框外侧
 * - defLabel：针脚定义（definition），绘制在节点框内侧
 */
const PORT_MARKUP = [
  { tagName: 'circle', selector: 'circle' },
  { tagName: 'text', selector: 'label' },
  { tagName: 'text', selector: 'defLabel' },
]

/** 导线标签的白底块（线号 / 线色 / 线径）：X6 标签 markup 自带 body rect，
 * 默认是透明的 —— 这里填白并留一点内边距，画出与设计样图一致的白底黑字。
 * 导出侧 svg-wire-style#normalizeEdgeLabels 也是把同一个 rect 填白，两侧口径一致。 */
const WIRE_LABEL_BODY = {
  fill: '#ffffff',
  stroke: 'none',
  refWidth: '120%',
  refHeight: '140%',
  refX: '-10%',
  refY: '-20%',
}

/** 端口标签公共样式 */
const PORT_LABEL_ATTRS = {
  fontSize: 9,
  fill: '#000000',
  textVerticalAnchor: 'middle',
  pointerEvents: 'none',
  // 白色描边光晕：只对**同层**元素有效（例如文字压到端口圆点）。
  // ⚠️ 它挡不住导线：X6 里边取 max(zIndex)+1=2、节点是 1，导线永远画在文字之上。
  // 所以「端口文字被导线穿过」只能靠下面的 x/y 让位解决，别指望这个 stroke。
  paintOrder: 'stroke',
  stroke: '#ffffff',
  strokeWidth: 2.4,
  strokeLinejoin: 'round',
}

/** 端口分组（top/bottom/left/right）：label 在框外、defLabel 在框内 */
const PORT_GROUPS: Record<string, any> = {
  // 框外的针脚号文字一律「贴着端口、朝一侧让开」而不是居中压在端口上：
  // X6 的层级是「边 > 节点」，导线永远画在文字之上，白色描边光晕挡不住导线，
  // 所以导线正好从端口垂直出去时会把居中的文字拦腰截断（用户截图里的 CN15-2）。
  // 改成 textAnchor:start + 小间距，让文字整体落到导线右侧，导线从文字左边擦过。
  // 间距 5px 的依据：最粗的导线 3px（双色主边，半宽 1.5px）+ 文字白描边外扩 1.2px，
  // 5 - 1.2 = 3.8 > 1.5，留有余量。
  // 垂直间距 -11/+13 的依据：orth 路由在「同一侧的多个端口互连」时会贴着框边拉横线，
  // 实测横线距框边仅 3~6px；原来的 -8/+10 会让横线正好从文字上缘切过去。
  // 让文字中心离框边 11px（字高 9px → 上缘离框边 6.5px）避开贴边横线。
  top: {
    position: 'top',
    markup: PORT_MARKUP,
    attrs: {
      // 端口圆点填充透明：画布底色（#f4f7fc）能透过去，避免圆环内出现一块白底
      circle: { r: 2.5, magnet: true, stroke: '#8aa2c8', strokeWidth: 1.2, fill: 'transparent' },
      label: { ...PORT_LABEL_ATTRS, textAnchor: 'start', x: 5, y: -11 },
      defLabel: { ...PORT_LABEL_ATTRS, textAnchor: 'middle', y: 11 },
    },
  },
  bottom: {
    position: 'bottom',
    markup: PORT_MARKUP,
    attrs: {
      circle: { r: 2.5, magnet: true, stroke: '#8aa2c8', strokeWidth: 1.2, fill: 'transparent' },
      label: { ...PORT_LABEL_ATTRS, textAnchor: 'start', x: 5, y: 13 },
      defLabel: { ...PORT_LABEL_ATTRS, textAnchor: 'middle', y: -11 },
    },
  },
  left: {
    position: 'left',
    markup: PORT_MARKUP,
    attrs: {
      circle: { r: 2.5, magnet: true, stroke: '#8aa2c8', strokeWidth: 1.2, fill: 'transparent' },
      label: { ...PORT_LABEL_ATTRS, textAnchor: 'end', x: -6 },
      defLabel: { ...PORT_LABEL_ATTRS, textAnchor: 'start', x: 8 },
    },
  },
  right: {
    position: 'right',
    markup: PORT_MARKUP,
    attrs: {
      circle: { r: 2.5, magnet: true, stroke: '#8aa2c8', strokeWidth: 1.2, fill: 'transparent' },
      label: { ...PORT_LABEL_ATTRS, textAnchor: 'start', x: 6 },
      defLabel: { ...PORT_LABEL_ATTRS, textAnchor: 'end', x: -8 },
    },
  },
}

/**
 * 绞接点的端口分组：方位与 {@link PORT_GROUPS} 完全一致，但端口本体渲染为**不可见**。
 *
 * 后端（2026-09-17 起）会为绞接点按导线来向下发方向性端口，用来把多根线分摊到
 * 圆点的四个方向、避免全挤在一点；这些端口是纯路由锚点，圆点上不能出现可见的连接桩圆圈。
 * `magnet: true` 保留，手动改线时仍可吸附。
 */
const HINGE_PORT_GROUPS: Record<string, any> = Object.fromEntries(
  Object.entries(PORT_GROUPS).map(([name, group]) => [
    name,
    {
      ...group,
      attrs: {
        ...(group as any).attrs,
        circle: { r: 0, magnet: true, stroke: 'none', fill: 'none' },
        label: { ...PORT_LABEL_ATTRS, text: '', fill: 'none', stroke: 'none' },
        defLabel: { ...PORT_LABEL_ATTRS, text: '', fill: 'none', stroke: 'none' },
      },
    },
  ]),
)

/**
 * 对接插件的端口分组：与 {@link PORT_GROUPS} 布局完全一致，但**不画连接桩圆点**
 * （2026-10-16 用户要求：插件上的线要「直接连到插件本体上」，取消上下两个淡蓝小圆环）。
 *
 * 与 {@link HINGE_PORT_GROUPS} 的关键区别：**命中区域必须原样保留**——用户点名要求
 * 「可以把连接的线拖到其他节点上」，所以不能像绞接点那样把圆缩成 r:0：
 * - `stroke: 'none'` 只去掉圆环描边（唯一的可见部分）；
 * - `fill: 'transparent'` 沿用原值 —— transparent 是有效色值，浏览器**照常派发指针事件**，
 *   圆盘的点击/悬停命中区域与改动前逐一相同（视觉消失 ≠ 命中消失）；
 * - `magnet: true` 保留 → 从插件拖出新线、端点吸附回插件、hover 反馈
 *   （`.x6-port:hover circle` 蓝点）与拖拽期 X6 高亮圈全部照常。
 *
 * ⚠️ 载入时必须**强制覆盖**数据里的 `ports.groups`（见 addX6Node 的 isTerminal 分支）。
 * X6 的 `toJSON` 会把 groups 完整写进保存的 JSON（含旧的可见圆环定义，实测确认），
 * 不覆盖就会出现「改完新图没有圆环、老图/存过再开的图圆环又回来」。
 */
const TERMINAL_PORT_GROUPS: Record<string, any> = Object.fromEntries(
  Object.entries(PORT_GROUPS).map(([name, group]) => [
    name,
    {
      ...group,
      attrs: {
        ...(group as any).attrs,
        // r 保持 2.5：命中区域与改动前完全一致，不改变手动连线的吸附手感
        circle: { r: 2.5, magnet: true, stroke: 'none', fill: 'transparent' },
      },
    },
  ]),
)

/**
 * 继电器连接桩分组：绝对百分比定位，位置表见 `@/components/nodes/relayPorts`
 * （连接桩固定落在「内层引线 × 外层边框」的交点；引脚编号已画在符号内部，连接桩不再重复出字）。
 */
const RELAY_PORT_GROUP = createRelayPortGroup(PORT_MARKUP, PORT_LABEL_ATTRS)

/**
 * 按当前缩放同步连线吸附半径：图坐标半径 = 屏幕像素目标 / scale。
 * 结果钳制在 8 ~ 120，避免极端缩放产生异常吸附范围。
 */
function syncSnapRadius() {
  if (!graph) return
  const scale = graph.zoom() || 1
  const radius = Math.min(120, Math.max(8, Math.round(SNAP_RADIUS_SCREEN / Math.max(scale, 0.05))))
  const connecting = graph.options?.connecting
  if (connecting) {
    connecting.snap = { radius }
  }
}

onMounted(() => {
  // 注册 Vue 形状节点（全局只需执行一次）
  if (!nodesRegistered) {
    registerVueNodes()
    nodesRegistered = true
  }
  // 注册「几乎对齐即拉直」路由（全局只需执行一次），避免导线中间出现 1~4px 的小折
  registerStraighteningRouter()
  // 模块框连接桩（mini 插头）的端口布局：锚点 = 插头头部，导线接在头上而不是框边
  registerModulePlugPortLayouts()
  // 线束落点锚点 + 指针跟踪：让「接到线束上的导线」落在用户放下的位置
  registerHarnessAttachAnchor()
  setupHarnessAttachTracking()
  if (!containerRef.value) {
    return
  }
  // 监听器需在创建 graph 之前挂载，以覆盖 dispose 后回调的最早触发窗口
  window.addEventListener('error', handleX6DanglingTimerError)
  graph = new Graph({
    container: containerRef.value,
    background: { color: '#f4f7fc' },
    grid: {
      size: 8,
      visible: true,
      type: 'dot',
      args: {
        color: '#c7d4e8',
        thickness: 1,
      },
    },
    // autoResize 通过 ResizeObserver 监听容器尺寸变化，在 x6 dispose 后仍可能回调
    // 触发内部的 d3-timer 过渡读取已销毁的 effect（Cannot read properties of undefined
    // reading 'startTime'）。容器已是铺满的全屏尺寸，关闭自动缩放无副作用。
    autoResize: false,
    /**
     * 平移：左键拖已让给「框选」，所以平移改为
     *   - 中键拖（mouseWheelDown）
     *   - 滚轮（mouseWheel，Ctrl+滚轮仍是缩放）
     *   - 空格 + 左键拖（X6 的 modifiers 是插件级开关、与框选互斥，见下面自己转交的处理）
     * `modifiers: []` 表示不需要修饰键即可平移；框选只监听左键，两者事件类型不重叠，
     * 因此 X6 的 resolvePanningSelectionConflict() 不会把平移关掉。
     */
    panning: {
      enabled: true,
      // rightMouseDown：右键拖动画布（对空白/节点/导线一律生效）
      // mouseWheelDown：中键拖动；mouseWheel：滚轮
      eventTypes: ['rightMouseDown', 'mouseWheelDown', 'mouseWheel'],
      modifiers: [],
    },
    mousewheel: { enabled: true, modifiers: 'ctrl', minScale: 0.2, maxScale: 3 },
    interacting: {
      nodeMovable: true,
      // 双色线副边（内层色线）不可单独拖动：必须随主边一起动（整体性见 syncDualSubFrom）
      edgeMovable: (view: any) => !isDualSubEdge(view.cell),
      edgeLabelMovable: true,
      magnetConnectable: true,
    },
    connecting: {
      // 初值；实际由 syncSnapRadius() 按当前缩放换算（保证屏幕上恒为约 SNAP_RADIUS_SCREEN px）
      snap: { radius: SNAP_RADIUS_SCREEN },
      allowBlank: false,
      // 允许把连线连到「一条导线上的任意一点」（T 形分支）：X6 默认 false → 只能连节点/连接桩。
      // 唯一例外：不许吸到「自己那对双色线的主/副边」上 —— 副边与主边同位置且更靠上，
      // 拖主边端点时会优先吸到自己的副边，再经镜像把副边端点设成它自己（自引用）→ 内层线路径退化消失。
      // 候选是节点/端口时一律放行（函数形态下 X6 对每个候选都会调用本函数）。
      allowEdge: (args: any) => {
        const edgeCell = args?.edge
        const cand = args?.type === 'target' ? args?.targetCell : args?.sourceCell
        return !edgeCell || !cand || !cand.isEdge?.() || !isSameDualPair(edgeCell, cand)
      },
      allowMulti: true,
      highlight: true,
      // 拐角一律直角（项目标准），交互中新拉出的导线也不做圆角过渡
      connector: { name: 'normal' },
      router: { name: 'orth' },
      createEdge() {
        const edge = graph!.createEdge({
          attrs: {
            // 手动连线不显示箭头，与后端渲染的连线样式保持一致；粗细走项目标准外径
            line: { stroke: '#1e40af', strokeWidth: resolveWireWidths().outer, targetMarker: null },
          },
        })
        // 手绘的导线也要带端点手柄：可改接到别的节点/导线，或拖到导线上做 T 形分支
        // （落点尚未确定，稍后由 edge:change:target 再同步一次，交接处会把手柄去掉）
        syncEdgeEndTools(edge)
        return edge
      },
    },
  })
  graph.use(
    new Selection({
      enabled: true,
      // 框选：在空白处按住左键拉出选框，框中的节点与导线一起选中，随后拖动其中任意一个即可批量移动。
      rubberband: true,
      // 框选必须能选中导线：线束横线、分支线都是边，rubberEdge 默认 false 会选不中
      rubberNode: true,
      rubberEdge: true,
      // 只认左键：中键留给平移，避免中键拖也被判成框选
      eventTypes: ['leftMouseDown'],
      // 需要多选：线束是「一组并排导线」的整体，选中其中一根要把整束一起选上；
      // 同时解锁 Ctrl/Cmd + 单击的增量选择，任意多个节点/导线可一起移动。
      multiple: true,
      showNodeSelectionBox: true,
      // 关闭「每根导线的矩形选中框」：线束是 N 条并排的自由点边，给每根线套大矩形既丑又相互重叠。
      // 导线本身仍可选中——X6 会给选中边的 <g> 加 `x6-edge-selected` 类，由下方 CSS 高亮线的颜色；
      // 整束范围改由自绘的 `.vc-harness-frame` 缩放框表达（点任一根线即显示整束包围框），信息不丢、视觉干净。
      showEdgeSelectionBox: false,
      // 双色线副边不参与选择（单击与框选都不进选中集）：选择、拖动、删除都以主边（整条双色线）为单位
      filter: (cell: any) => !isDualSubEdge(cell),
    }),
  )
  selectionPlugin = graph.getPlugin('selection') as any
  // 手动缩放：点击节点出现控制点，可放大缩小。缩放结果随 graph.toJSON() 一并保存/回显。
  // 注意 X6 的缩放手柄由 Transform 插件（而非 Selection）提供，句柄 DOM 挂在画布容器上，
  // 因此容器需要 position: relative（见 .circuit-viewer__canvas）。
  graph.use(createTransformPlugin())
  // 撤销 / 重做（Ctrl+Z / Ctrl+Y / Ctrl+Shift+Z，见 CircuitDetailView 的 handleKeydown）：
  // X6 自带 History 插件，无额外依赖。X6 拖拽/缩放会把整段鼠标操作合并成一个 batch，
  // 因此一次拖动只记一条历史，不会一像素一撤。
  // ⚠️ render() 外层包了「禁用 → 全量重建 → 清栈 → 启用」，载入/重排版不进撤销栈。
  graph.use(
    new History({
      /**
       * 连接桩改名走「自定义命令」：模型操作期间禁用 History，再由 renamePort 用
       * `history.push({ event: 'vc:rename-port', data })` 手工登记一条，
       * undo/redo 时在这里施加/回滚（为什么不能用普通事件 + batch：见 RenamePortCommand）。
       *
       * ⚠️ 不要用 `options.eventNames` 注册自定义事件：getOptions 会把
       * cell:added / cell:removed / cell:change:* 这些默认事件名过滤掉，
       * 而 startListening 只注册 eventNames 里的名字 —— 传了自定义事件名，
       * 普通模型变更（拖动、增删节点…）就全部不入栈了。
       */
      executeCommand: (cmd: any, revert: boolean) => {
        const d = cmd?.data as RenamePortCommand | undefined
        if (d?.cellId) applyRenamePort(d, revert)
      },
    }),
  )
  // 撤销 / 重做后同步属性面板：面板是「点击那一刻」的快照，而 undo/redo 直接改模型
  // （典型场景：连接桩改名的整个 batch 被一次撤销）→ 不补发的话端口列表还停在旧 id。
  // 只补发仍处于单选的节点；选中集被撤空时 selection:changed 已经收起面板。
  const syncPanelAfterHistory = () => {
    if (!graph) return
    const selected = graph.getSelectedCells()
    const only = selected[0]
    if (selected.length === 1 && only?.isNode()) {
      emitNodeDetail(only as Node)
    }
  }
  graph.on('history:undo', syncPanelAfterHistory)
  graph.on('history:redo', syncPanelAfterHistory)
  // 用户手拖节点改变尺寸（Transform 插件的 mouseup 收尾事件，仅真实拖拽时触发）；
  // 记下该节点的尺寸，供保存时写进顶层 `manualSizes`，让后端把它当"初始值"而非重算覆盖。
  // 注意：用 `node:resized` 而非 `node:change:size` —— 后者在加载时按显式尺寸创建节点也会触发，
  // 会把每个自适应节点误标为"手动"。
  graph.on('node:resized', ({ node }) => {
    const size = node.getSize()
    manualSizes[node.id] = [size.width, size.height]
    clearResizeSession()
    // 一次缩放结束：钉桩上下文失效（下次按下缩放手柄会重新截取）
    clearModulePlugResizePin()
  })
  // 混合缩放（双绞线）：X6 的等比开关区分不了手柄方向，这里逐帧按方向修正。
  // 注意必须在 Transform 之后注册 —— 插件是在自己的 resize 之后才 notify，
  // 这里的第二次 resize 才能覆盖本帧结果。
  graph.on('node:resizing', ({ node, x, y }) => {
    if (isHybridShape(node.shape)) {
      startResizeSession(node)
      applyHybridResize(node, x, y)
    }
    // 模块框 mini 插头：左右放大时把非拖拽边的插头钉在缩放前的绝对坐标上
    // （用户要求「circuit-element-plug 不能跟着移动」，见 useModulePlugResize）
    pinModulePlugsOnResizing(node)
  })
  // 捕获阶段记录手柄方向，抢在 Transform 的 startResizing 之前拿到未变形的起始尺寸
  graph.container.addEventListener('mousedown', onResizeHandleMouseDown, true)
  // 空格 + 左键拖 = 平移（见 setupSpacePanning）；中键拖 / 滚轮由 X6 的 panning 负责
  setupSpacePanning()
  // 右键拖 = 平移；右键单击仍走原有上下文菜单（见 setupRightDragPanTracking）
  setupRightDragPanTracking()
  // 屏蔽浏览器原生右键菜单 / 拖影 / 选择 / 中键自动滚动等默认「手势」
  suppressNativeGestures()
  // 框选/多选：属性面板是「单个图元」的面板，多选时收起，避免残留上一个图元的信息；
  // 选中集变空（点空白、或 Ctrl+Z 把正在编辑的图元撤没）同样收起，
  // 否则面板会继续展示一个已经不存在于画布上的图元。
  graph.on('selection:changed', ({ selected }: any) => {
    if (Array.isArray(selected) && selected.length !== 1) {
      emit('blank-click')
    }
  })
  // 控制台诊断钩子（`__VC_DIAG__()`），见 installDiagHook 注释
  installDiagHook()
/**
 * 把节点详情抛给父组件（右侧属性面板）。
 *
 * 两个调用方：`node:click`（用户点节点）与「撤销 / 重做后同步面板」——
 * 后者不经过点击，但面板展示的是点击那一刻的快照，undo/redo 直接改模型
 * 会让端口列表停在旧值，必须补发一次。id 在展开 data 之后覆盖，
 * 保证始终是 X6 真实节点 id（避免 data.id 不一致导致画布定位失败）。
 */
function emitNodeDetail(node: Node) {
  emit('cell-click', {
    type: 'node',
    data: {
      shape: node.shape,
      position: node.getPosition(),
      size: node.getSize(),
      ...(node.getData() || {}),
      id: node.id,
      // 携带连接桩列表，供属性面板展示/编辑端口 ID
      ports: node.getPorts().map((p) => ({ id: p.id, group: p.group })),
    },
  })
}

// 注册点击事件：通过 Vue emit 传递给父组件
graph.on('node:click', ({ node }) => {
  markResizeWidget(node)
  // 选中节点即离开线束：收起线束缩放框
  showHarnessFrame([])
  emitNodeDetail(node)
})
  graph.on('edge:click', ({ edge }) => {
    emit('cell-click', {
      type: 'edge',
      data: {
        source: edge.getSource(),
        target: edge.getTarget(),
        labels: edge.getLabels(),
        ...(edge.getData() || {}),
        // 当前线色（属性面板的色块要显示它）；data 里的 cssHex 是用户上一次调整的记录
        stroke: edge.attr('line/stroke'),
        // id 以 X6 真实边 id 为准，避免被 data 中的同名字段覆盖
        id: edge.id,
      },
    })
  })
  graph.on('blank:click', () => {
    // 点空白 = 取消选择：线束缩放框一并收起
    showHarnessFrame([])
    emit('blank-click')
  })
  // 线束：点在任意一根线上 → 整束一起选中（见 selectHarnessGroup 注释），并挂出整束缩放框
  graph.on('edge:click', ({ edge }) => {
    selectHarnessGroup(edge)
    showHarnessFrame(isHarnessEdge(edge) ? harnessSiblings(edge) : [])
    // 双色线点内层线时把选中落到主边上：副边不进选中集（见 Selection.filter），
    // 但「点到哪条线就选中哪条线」的语义要保住 —— 选择框照常出现，操作对象仍是整条双色线
    const main = dualMainEdgeOf(edge)
    if (main && graph && !graph.getSelectedCells().includes(main)) {
      graph.select(main)
    }
  })
  // 线束：拖动任意一根线 → 整束一起移动（X6 原生拖边只作用于被拖的那一条）
  graph.on('edge:mousedown', ({ edge, x, y }) => {
    // 多选状态（框选了多个图元）下把拖动交给 X6 的批量移动，
    // 否则线束整束拖动会与批量位移叠加、把这一束拉散
    if ((graph?.getSelectedCells().length ?? 0) > 1) return
    beginHarnessDrag(edge, x, y)
  })
    // 线束连接桩可拖动：调整桩位并同步该行横线
    setupHarnessPortDrag()
    // 模块框 mini 插头：按住插头本体沿所在边拖动摆位（头部保留拉线手势）
    setupModulePlugDrag()
  graph.on('edge:moving', ({ edge, x, y }) => {
    syncHarnessDrag(edge, x, y)
    // 逐帧路径走帧合并：一帧内多次触发时只做一次强制布局
    scheduleHarnessFrame()
  })
  graph.on('edge:moved', ({ edge }) => {
    endHarnessDrag(edge)
    refreshHarnessFrame()
  })
  // 端点改接后重新同步手柄：拖到导线上形成 T 形分支时，交接处那一端要撤掉手柄
  // 用户正在拖端点手柄期间，端点一变就**立刻**解除「后端折点」的钉住。
  // 关键在时机：X6 在拖拽过程中就会不断改 source/target，如果等到松手才释放，
  // 整段拖拽都还是「normal + 钉住折点」的状态，手感和改动前完全不同（用户反馈「拖不直」）；
  // 而且端点最终没变时（在同一个桩附近拖回原处）根本不会释放。
  // 反过来，「只是点一下手柄、端点没变」不会命中这里，后端算好的正交通道得以保留。
  const releaseIfUserDragging = (edge: any) => {
    const draggingPinnedEdge = getDraggingPinnedEdge()
    if (draggingPinnedEdge && draggingPinnedEdge === edge) {
      releasePinnedVertices(edge)
    }
  }
  graph.on('edge:change:source', ({ edge }) => {
    syncEdgeEndTools(edge)
    releaseIfUserDragging(edge)
    // 双色线副边跟随主边的端点（副边自身没有手柄，其变化只是镜像的回声，会被自然挡住）
    syncDualSubFrom(edge)
    // 端点坐标变了，线束包围盒也跟着变（拖动端点 / 整束缩放都会走这里）
    refreshHarnessFrame()
  })
  graph.on('edge:change:target', ({ edge }) => {
    syncEdgeEndTools(edge)
    releaseIfUserDragging(edge)
    syncDualSubFrom(edge)
    refreshHarnessFrame()
  })
  // 折点 / 路由变化（拖折点、解除后端折点钉住等）同样镜像给副边
  graph.on('edge:change:vertices', ({ edge }) => syncDualSubFrom(edge))
  graph.on('edge:change:router', ({ edge }) => syncDualSubFrom(edge))
  // move 在首次 setPosition 前触发；提前释放，避免第一帧将新端点斜接到旧折点。
  graph.on('node:move', ({ node }: any) => releaseNodePinnedVertices(node))
  // 松手时兜底；首次位置变化就释放旧折点，不能等到 moved 后才恢复自动路由。
  graph.on('node:moved', ({ node }: any) => {
    releaseNodePinnedVertices(node)
    // 松手即收起直线辅助（拖拽期间的提示到此结束）
    clearStraightGuides()
  })
  // 拖拽期「导线是否直线」辅助：X6 在节点拖动过程中持续派发 node:moving
  //（实现见 x6/es/view/node/index.js：dragNode 先于 notify，故事件里读到的已是新位置）。
  // ⚠️ 多选一起拖（Transform 插件按选中集合平移）**不会**派发 node:moving，而是逐个写坐标，
  // 因此再用 node:change:position 兜底；以「指针按下中」为前置，避免把程序化落位
  //（渲染落位、autoLayout、后端布局）误当成拖动。
  graph.on('node:moving', ({ node }: any) => {
    releaseNodePinnedVertices(node)
    updateStraightGuides(node)
  })
  graph.on('node:change:position', ({ node, options }: any) => {
    if (options?.ui || isPointerDown()) {
      // 多选拖动也经过这里；初始化落位时未按下鼠标，保留生成好的通道。
      releaseNodePinnedVertices(node)
      updateStraightGuides(node)
    }
  })
  graph.on('node:change:size', ({ node, options }: any) => {
    if (options?.ui || isPointerDown()) releaseNodePinnedVertices(node)
  })
  graph.on('blank:mousedown', () => clearStraightGuides())
  graph.on('blank:mouseup', () => clearStraightGuides())
  // 线束被删除后自动收起缩放框（refresh 里发现 cell 不存在会清空）；
  // 双色线的成对索引随 cell 一起清理（含换色降回单色时副边被移除的情况）
  graph.on('cell:removed', ({ cell }: any) => {
    unindexDual(cell)
    refreshHarnessFrame()
    // 被拖动的节点若在拖拽中被删掉，浮层也要跟着收起（否则会停在半空）
    clearStraightGuides()
  })
  // 平移 / 画布尺寸变化：缩放框挂的是容器像素坐标，必须跟着重算
  // 平移 / 画布尺寸变化：缩放框挂的是容器像素坐标，必须跟着重算；
  // 直线辅助浮层同理（坐标一旦失效就收起，等下一次拖拽重算）
  graph.on('translate', () => {
    refreshHarnessFrame()
    clearStraightGuides()
  })
  graph.on('resize', () => {
    refreshHarnessFrame()
    clearStraightGuides()
  })
  // 同步缩放比例给父组件（手动滚轮缩放与程序化缩放都会触发）
  graph.on('scale', ({ sx }) => {
    if (!programmaticScale) {
      userZoomed = true
    }
    // 吸附半径随缩放换算，保证屏幕上恒定可命中（见 SNAP_RADIUS_SCREEN）
    syncSnapRadius()
    // 低缩放分级降噪：小字不可读时隐掉，放大恢复（见 DECLUTTER_* 阈值）
    syncZoomDeclutter(sx)
    // 线束缩放框同理随缩放重算
    refreshHarnessFrame()
    // 缩放会改变浮层的屏幕坐标基准：收起，下一次拖拽时按新缩放重算
    clearStraightGuides()
    emit('scale-change', sx)
  })

  // 首次同步一次容器尺寸，并持续监听容器尺寸变化
  resizeObserver = new ResizeObserver(() => {
    syncGraphSize()
  })
  // 监听「布局盒子」（容器的父级）而非 X6 容器本身，原因见 getLayoutBox()
  resizeObserver.observe(getLayoutBox() ?? containerRef.value)
  syncGraphSize()

  render()
  // 渲染后 fitContent() 会改变缩放，这里再同步一次吸附半径
  syncSnapRadius()
})

/**
 * 抑制 @antv/x6 已知 d3-timer 残留回调：x6 的遗留 d3-timer Transition / 渲染调度
 * 在 graph.dispose() 之后仍可能触发一次 setTimeout，回调 CellView.reportAllChanges
 * 读取已被销毁的 effect 上的 startTime，抛出
 * `Cannot read properties of undefined (reading 'startTime')`。
 *
 * 该回调无法被业务代码取消（d3-timer 的 setTimeout 已在调度队列中），
 * 故在 viewer 生命周期内挂载一个**仅匹配此特定错误**的 window error 监听器，
 * 在卸载时移除，避免污染控制台与影响功能。
 *
 * 监听器仅在 CircuitDiagramViewer 存活期间生效，组件外/未挂载时不拦截任何错误。
 */
function handleX6DanglingTimerError(event: ErrorEvent) {
  const message = event?.message || ''
  const stack = (event?.error && (event.error as Error).stack) || ''
  if (
    message.includes("reading 'startTime'") &&
    (stack.includes('reportAllChanges') || message.includes('startTime'))
  ) {
    // 仅抑制已知的 x6 d3-timer 残留回调，不影响其它错误
    event.preventDefault()
  }
}

/**
 * 现场诊断钩子：排查「导线保存后重开没连上」这类问题用，不参与任何业务逻辑。
 *
 * <p>远端只能看到用户截图、拿不到画布数据时，让用户在编辑页控制台执行：
 * <pre>copy(__VC_DIAG__())</pre>
 * 就能一次性拿到：每条边的端点引用、端点**实际渲染位置**与目标端口位置的偏差、
 * 每个节点的尺寸/线号/端口定义。偏差为 0 说明连得上，偏差很大就说明端口没找到。
 *
 * <p>之所以要算「实际渲染位置」：只有它能区分「边引用的是端口」和「边退化到了
 * 节点边界/自由点」—— 这两种在数据里长得完全不一样，但在截图上看都是"没连上"。
 */
function installDiagHook() {
  ;(window as any).__VC_DIAG__ = () => {
    const g = graph
    if (!g) return '尚未初始化（画布还没创建）'
    const round = (p: any) => {
      if (!p) return null
      const o = typeof p.toJSON === 'function' ? p.toJSON() : p
      const x = Number(o.x)
      const y = Number(o.y)
      return Number.isFinite(x) && Number.isFinite(y) ? { x: Math.round(x), y: Math.round(y) } : null
    }
    /**
     * 端口在图坐标系里的位置。
     *
     * ⚠️ `getPortsPosition(groupName)` 收的是**分组名**、返回 `{ 端口id: {position, angle} }`，
     * 其中 position 是**节点局部坐标**（0..width / 0..height），必须加上节点位置才是图坐标。
     * 直接拿它当 `Point` 用会得到 `{x: undefined}`。
     */
    const portPosOf = (end: any) => {
      if (!end || end.cell == null || end.port == null) return null
      const n: any = g.getCellById(String(end.cell))
      if (!n || !n.isNode()) return null
      const pid = String(end.port)
      const groups = new Set<string>((n.getPorts() || []).map((p: any) => p.group))
      for (const grp of groups) {
        try {
          const hit = (n.getPortsPosition(grp) || {})[pid]
          if (hit?.position) {
            const pos = n.getPosition()
            return round({ x: pos.x + hit.position.x, y: pos.y + hit.position.y })
          }
        } catch {
          // 该分组无布局定义时跳过
        }
      }
      return null // 端口不存在 —— 正是"导线引用了一个画不出来的端口"
    }
    const nodes = g.getNodes().map((n) => ({
      id: n.id,
      shape: n.shape,
      position: n.getPosition(),
      size: n.getSize(),
      labels: (n.getData() || {}).labels ?? null,
      ports: (n.getPorts() || []).map((p: any) => ({ id: p.id, group: p.group, args: p.args })),
    }))
    const edges = g.getEdges().map((e) => {
      const view: any = g.findViewByCell(e)
      const at = (ratio: number) => {
        try {
          return round(view?.getPointAtRatio?.(ratio))
        } catch {
          return null
        }
      }
      const s: any = e.getSource()
      const t: any = e.getTarget()
      const sp = portPosOf(s)
      const tp = portPosOf(t)
      const sr = at(0)
      const tr = at(1)
      const dist = (a: any, b: any) =>
        a && b && typeof a === 'object' && typeof b === 'object'
          ? Math.round(Math.hypot(a.x - b.x, a.y - b.y))
          : null
      return {
        id: e.id,
        source: s,
        target: t,
        // 端点引用的端口**实际位置** vs 边末端的**渲染位置**：偏差 > 2 就说明没连到端口上
        sourcePortPos: sp,
        sourceRenderPos: sr,
        sourceDelta: dist(sr, sp),
        targetPortPos: tp,
        targetRenderPos: tr,
        targetDelta: dist(tr, tp),
      }
    })
    // build 标记用来确认线上/本地跑的是不是含最新修复的代码（改这块代码时顺手更新）
    return JSON.stringify({ build: '2026-10-20T14:25+08:00', nodes, edges }, null, 2)
  }
}

onBeforeUnmount(() => {
  delete (window as any).__VC_DIAG__
  // 先摘掉挂在 window 上的拖动禁选监听（容器 DOM 销毁不会带走它们）
  releaseDragSelect?.()
  releaseDragSelect = null
  // 先断开尺寸观察者，避免 dispose 之后再触发 resize
  if (resizeObserver) {
    resizeObserver.disconnect()
    resizeObserver = null
  }
  if (graph) {
    // 先停用交互/滚轮缩放，避免在 dispose 过程中再触发新的 setTimeout
    try {
      graph.disableMouseWheel?.()
    } catch {
      /* noop */
    }
    // 摘掉捕获阶段的手柄监听（挂在容器 DOM 上，dispose 不会自动清理）
    try {
      graph.container.removeEventListener('mousedown', onResizeHandleMouseDown, true)
      graph.container.removeEventListener('mousedown', onModulePlugDragDown, true)
      graph.container.removeEventListener('mousedown', onModulePlugResizeDown, true)
    } catch {
      /* noop */
    }
    // 拖动插头途中卸载：收掉 window 监听并平衡 batch，避免撤销栈留下未闭合的批次
    window.removeEventListener('mousemove', onModulePlugDragMove, true)
    window.removeEventListener('mouseup', onModulePlugDragEnd, true)
    if (modulePlugDrag?.moved) {
      try {
        graph.stopBatch('vc-module-plug-move')
      } catch {
        /* noop */
      }
    }
    modulePlugDrag = null
    // 缩放钉桩上下文一并清掉（持有着节点引用，避免残留）
    clearModulePlugResizePin()
    // 必须在 dispose 之前清手柄：dispose 时 model 已先销毁，插件内的清理会失效
    disposeTransformPlugin()
    graph.dispose()
    graph = null
  }
  // d3-timer 的回调会在 graph.dispose() 之后才触发一次，
  // 此刻本组件的卸载已经完成、已无法在 unmount 同步阶段内拦截。
  // 因此延迟移除监听器，保留一个安全窗口（1.5s）覆盖 d3-timer 的
  // 残余 setTimeout 触发时间，期间仅过滤已知 x6 d3-timer startTime 错误。
  window.setTimeout(() => {
    window.removeEventListener('error', handleX6DanglingTimerError)
  }, 1500)
})

watch(
  () => props.circuitJson,
  () => render(),
)

/**
 * 渲染入口：包一层 History（撤销栈）开关。
 *
 * 载入 / 重排版是一次「全量重建」（clearCells + 逐个 add），这些程序性改动
 * **不能进撤销栈** —— 否则用户第一次 Ctrl+Z 就把整张图撤回到空白。
 * 渲染期间禁用 History，结束后清栈再启用：「载入后的状态」即撤销基线。
 */
function render() {
  if (!graph) return
  graph.disableHistory()
  try {
    renderCells()
  } finally {
    // 端口引用索引只在一次入图过程中有效：渲染结束即释放，
    // 避免后续（调色板新建等）误用上一张图的引用集合。
    edgePortRefs = null
    graph.cleanHistory()
    graph.enableHistory()
  }
}

function renderCells() {
  if (!graph) {
    return
  }
  clearResizeWidgets()
  graph.clearCells()
  // 旧 cell 已全部清除：线束缩放框记录的 id 随之失效，直接收起
  showHarnessFrame([])
  // 旧 edge 已被清除，丢弃其标注原文记录
  rawLabelTexts = new WeakMap()
  // 重新渲染会换一份数据，坐标系来源标记随之失效，由下面的分支按新数据重新判定
  backendLayout = ''
  backendLayoutVersion = null
  // 手动缩放记录也随之清空，按新数据里的 `manualSizes` 重新填充（见下方分支），避免跨图泄漏
  manualSizes = {}
  errorMessage.value = ''
  // 新内容渲染后允许自动适配一次（用户此前的缩放操作不再沿用）
  userZoomed = false
  let addedNodes = 0
  let addedEdges = 0

  if (!props.circuitJson) {
    errorMessage.value = '暂无电路图数据'
    return
  }

  let data: any
  try {
    data =
      typeof props.circuitJson === 'string'
        ? parseJsonPreservingIds(props.circuitJson)
        : props.circuitJson
  } catch {
    errorMessage.value = '电路图数据解析失败'
    return
  }

  // 格式一：原始连接数据数组（componentNumber/pinNumber/wireNumber）
  if (Array.isArray(data) && data.some((item) => item && 'componentNumber' in item)) {
    portDefinitionIndex = new Map()
    portNeighborOrderIndex = new Map()
    const { nodes, edges } = transformCircuitData(data)
    layoutCircuitNodes(nodes)
    for (const node of nodes) {
      addCircuitNode(node)
      addedNodes++
    }
    for (const edge of edges) {
      addCircuitEdge(edge)
      addedEdges++
    }
  }
  // 格式二：X6 图 JSON（nodes + edges）
  else if (
    data &&
    (Array.isArray(data.nodes) ||
      Array.isArray(data.cells) ||
      Array.isArray(data.edges) ||
      Array.isArray(data.wires))
  ) {
    const nodeItems: any[] = data.cells || data.nodes || []
    const edgeItems: any[] = data.edges || data.wires || []
    /**
     * 先把「导线引用了每个节点的哪些端口」扫出来。
     *
     * <p>必须**在入图之前**扫：`data.cells` 是节点与导线混排的，导线可能排在它的
     * 端点节点之前；节点在 addX6Node 里重建连接桩时就要知道自己被引用了哪些 id。
     */
    edgePortRefs = new Map<string, Set<string>>()
    for (const it of [...nodeItems, ...edgeItems]) {
      if (!it || !(it.source || it.target || it.from || it.to)) continue
      for (const end of [it.source ?? it.from, it.target ?? it.to]) {
        if (!end || typeof end !== 'object' || end.cell == null || end.port == null) continue
        const cid = String(end.cell)
        const pid = String(end.port)
        let set = edgePortRefs.get(cid)
        if (!set) {
          set = new Set<string>()
          edgePortRefs.set(cid, set)
        }
        set.add(pid)
      }
    }
    // 导线上的针脚定义（lineAttribute.definition）→ 索引到对应连接桩，供节点端口标签展示
    portDefinitionIndex = buildPortDefinitionIndex([...nodeItems, ...edgeItems])
    // 端口「邻居坐标」索引：同侧多端口按各自目标位置排序后再均分，避免连线交叉重叠
    portNeighborOrderIndex = buildPortNeighborOrderIndex([...nodeItems, ...edgeItems])
    /**
     * 坐标系来源：后端确定性布局会把坐标一并输出（顶层 `layout: 'deterministic'`）。
     * 这种坐标是按几何算出来的，必须**原样采用** —— 再跑一次 Dagre 等于把排版结果丢掉
     * （拆桩后的插件列、电源/接地分带都会失效）。
     *
     * `manualLayout: true` 是**保存时由前端写回**的标记，表示「这份坐标是用户在画布上
     * 摆好的定稿」，同样必须原样采用。
     *
     * ⚠️ 少了这个标记就是一场灾难：前端保存时只有 `backendLayout` 非空才写 `layout`，
     * 而手工创建的图（右键添加 / 调色板拖出来的）根本没有后端坐标，于是存盘里没有任何
     * 坐标系标记；下次打开就被 Dagre **从头重排**（`layoutX6Nodes` 只喂 id + 尺寸、
     * 不看存盘 position），用户摆好的节点全体位移几百像素。更糟的是**线束的横线是
     * 自由点导线**（两端存坐标、不挂节点），节点被重排后它原地不动 ——
     * 画面表现就是「保存前明明连着，重新进入就没连上」。
     *
     * 无任何标记（AI 出图 / 历史数据）时维持旧行为：模型给的坐标不可信，用 Dagre 重排。
     */
    backendLayout = typeof data.layout === 'string' ? data.layout : ''
    const positionsLocked = backendLayout === LAYOUT_DETERMINISTIC || (data as any)?.manualLayout === true
    // 顶层的坐标契约版本同样要带回保存（见 backendLayoutVersion 注释）
    const incomingLayoutVersion = Number((data as any)?.layoutVersion)
    backendLayoutVersion = Number.isFinite(incomingLayoutVersion) ? incomingLayoutVersion : null
    // 还原手动缩放记录：只接受「值为两个大于 0 的有限数字」的条目，畸形数据静默忽略
    const incomingManualSizes = (data as any)?.manualSizes
    if (incomingManualSizes && typeof incomingManualSizes === 'object') {
      for (const id of Object.keys(incomingManualSizes)) {
        const v = incomingManualSizes[id]
        if (
          Array.isArray(v) &&
          v.length === 2 &&
          v.every((n) => typeof n === 'number' && Number.isFinite(n) && n > 0)
        ) {
          manualSizes[id] = [v[0], v[1]]
        }
      }
    }
    const layoutPositions = positionsLocked
      ? new Map<string, { x: number; y: number }>()
      : layoutX6Nodes(nodeItems, edgeItems)
    nodeItems.forEach((item, index) => {
      if (item && (item.source || item.target || item.from || item.to)) {
        addX6Edge(item)
        addedEdges++
      } else {
        if (addX6Node(item, index, layoutPositions.get(item?.id))) {
          addedNodes++
        }
      }
    })
    // 先加「以节点为端点」的导线，再加「以导线为端点」的分支（T 形接线），
    // 避免分支先于被依附的导线渲染而短暂悬空（用户手动连到线上的点会产生这种目标）。
    const edgeIdSet = new Set<string>()
    for (const it of edgeItems) {
      if (it && it.id != null) edgeIdSet.add(String(it.id))
    }
    const cellIdOf = (end: any) => String((end && typeof end === 'object' ? end.cell : end) ?? '')
    const refsEdge = (it: any) =>
      edgeIdSet.has(cellIdOf(it?.source ?? it?.from)) ||
      edgeIdSet.has(cellIdOf(it?.target ?? it?.to))
    const orderedEdges = [
      ...edgeItems.filter((it) => !refsEdge(it)),
      ...edgeItems.filter((it) => refsEdge(it)),
    ]
    for (const item of orderedEdges) {
      addX6Edge(item)
      addedEdges++
    }
    // 所有 cell 都已加入：先把绞接点相互连接的导线改黑并入队，再统一抬到最顶层（必须放在最后）
    restyleSerialLinks()
    raiseSerialLinks()
    // 登记双色线「主边 ↔ 副边」成对关系：副边去手柄、不可单独拖动/选择，主边变化镜像给副边
    indexDualPairs()
    // 连线宽以项目标准为准（后端出图的线宽是历史口径），放在成对判定之后统一重算
    applyStandardWireWidths()
    // ⚠️ 线色标注避让不在此处同步跑：X6 的渲染是异步队列（Scheduler），此刻端口文字/
    // 标注盒还没刷进 DOM，getBoundingClientRect 读到空 → 避让判不到碰撞。
    // 改到下面 fitContent 的 rAF 回调里、DOM 布局完成后再跑（见 render() 末尾）。
  } else {
    errorMessage.value = '电路图数据为空或格式不支持'
    return
  }

  if (addedNodes === 0 && addedEdges === 0) {
    errorMessage.value = '电路图数据为空或暂不支持渲染'
    return
  }
  // 缩放并居中内容，保持原始比例，最小内边距 40px
  fitContent()
  // Vue 自定义节点挂载完成后内容区域才完整，下一帧再适配一次，避免内容滞留在左上角
  requestAnimationFrame(() => {
    if (graph && !userZoomed) {
      fitContent()
    }
    // 线色标注避让（P0）：边标签的 DOM 比端口文字还晚若干帧才 flush（X6 异步 Scheduler
    // 逐批渲染，实测首帧只有部分边的 labelContainer 就位），getBoundingClientRect 会读到空。
    // 因此轮询到「所有带标注边的 label rect + path 都就位」再跑，最多 10 帧兜底。
    runAvoidWhenLabelsReady()
  })
}

/** 简单网格布局（用于原始连接数据转换后的节点） */
function layoutCircuitNodes(nodes: CircuitNode[]) {
  const columns = Math.ceil(Math.sqrt(nodes.length)) || 1
  nodes.forEach((node, index) => {
    node.x = (index % columns) * 240 + 40
    node.y = Math.floor(index / columns) * 120 + 40
  })
}

function addCircuitNode(node: CircuitNode) {
  if (!graph) {
    return
  }
  const subText = [node.componentNumber, node.pinNumber].filter(Boolean).join(' · ')
  graph.addNode({
    id: node.id,
    x: node.x,
    y: node.y,
    width: 180,
    height: 64,
    shape: 'rect',
    attrs: {
      body: { fill: '#ffffff', stroke: '#8aa2c8', strokeWidth: 1.2, rx: 4, ry: 4 },
      label: {
        text: subText ? `${node.name || node.id}\n${subText}` : node.name || node.id,
        refX: 0.5,
        refY: 0.5,
        textAnchor: 'middle',
        textVerticalAnchor: 'middle',
        fontSize: 11,
        fontWeight: 600,
        fill: '#1b2a44',
      },
    },
    data: node,
  })
}

function addCircuitEdge(edge: CircuitEdge) {
  if (!graph) {
    return
  }
  graph.addEdge({
    id: edge.id,
    source: edge.source,
    target: edge.target,
    // 两端形状决定 routers：模块框插头端口走 manhattan（避障），其余 orth（见 edge-router）
    router: routerForEdge(graph, edge.source, edge.target),
    connector: { name: 'normal' },
    attrs: {
      line: {
        targetMarker: null,
        stroke: edge.outerColor,
        strokeWidth: resolveWireWidths().outer,
      },
    },
    labels: [
      {
        attrs: {
          // 白底块：X6 标签默认 markup 自带 body rect（导出侧 normalizeEdgeLabels 填的就是它），
          // 画布侧同样填白，让线号/线色文字压线时可读（2026-10-16 用户要求）
          body: WIRE_LABEL_BODY,
          label: {
            text: edge.wireNumber,
            fontSize: 9,
            fill: '#888888',
            // 白色描边光晕（仅对同层元素有效）
            // ⚠️ 挡不住导线：X6 的边永远在节点层之上，「文字被导线穿过」不是 stroke 能解决的
            paintOrder: 'stroke',
            stroke: '#ffffff',
            strokeWidth: 2.6,
            strokeLinejoin: 'round',
          },
        },
        // 垂直于导线的偏移：让色标落在导线旁而非压在线/折点上。
        // 边标签的垂直位移只能用 position.offset（X6 只读 pos.distance/pos.offset，attrs.label.refX/refY 无效）
        position: { distance: 0.5, offset: -18 },
      },
    ],
    data: edge,
  })
}

/**
 * 标准尺寸形状：忽略存图里的 `size`、强制当前标准尺寸。
 *
 * 这类符号（对接插件 / 接地 / 继电器）的标准尺寸会随设计口径调整，而历史/后端 JSON 里每个节点
 * 自带 `size` ——「存图优先」会让只改 SHAPE_SIZES 对老图完全无效，且一保存旧值又被写回。
 * 例外：用户手动拖过的节点（尺寸记录在顶层 `manualSizes`，见 node:resized）照常保留。
 *
 * 2026-11-10：按《节点高度和宽度》文件统一（mm × 4 → 画布单位），接地 60×40 → 19.476×6.068、
 * 继电器 224×80 → 221.66×77.52 都要对老图生效，故一并纳入；绞接点在下方单独固定，无需登记。
 */
const STANDARD_SIZE_SHAPES = new Set(['circuit-terminal', 'circuit-ground', 'circuit-relay'])

/**
 * 只锁「高度轴」的标准尺寸形状：元件框宽度由后端按框内文字与端口数自适应（NodeAutoSizer），
 * 存图宽度必须照用；高度是设计口径（25mm = 100 单位），若沿用「存图优先」，老图里的 60 会一直压住
 * 新口径，所以高度单独归一。用户手拖过的节点（manualSizes）两轴都照旧保留。
 */
const STANDARD_HEIGHT_SHAPES = new Set(['circuit-component', 'circuit-component-incomplete'])

/** 读取节点用于布局/渲染的尺寸（与 addX6Node 一致） */
function resolveLayoutSize(shape: string, item: any): { width: number; height: number } {
  const effective = shape === 'circuit-connector' ? 'circle' : shape
  if (effective === 'circle') return SHAPE_SIZES.circle!
  const id = String(item?.id ?? '')
  const manual = !!(id && manualSizes[id])
  if (STANDARD_SIZE_SHAPES.has(effective) && !manual) {
    return SHAPE_SIZES[effective] ?? { width: 160, height: 60 }
  }
  const size = (item.size || SHAPE_SIZES[effective] || { width: 160, height: 60 }) as {
    width: number
    height: number
  }
  if (STANDARD_HEIGHT_SHAPES.has(effective) && !manual) {
    return { ...size, height: SHAPE_SIZES[effective]!.height }
  }
  return size
}

/** 取连线端点的节点 id（兼容 string / { cell } / { node }） */
function terminalId(end: any): string {
  if (end == null) return ''
  if (typeof end === 'string') return end
  return end.cell || end.node || ''
}

/**
 * 电源 / 接地判定（布局分带用）。口径同时覆盖两种来源：
 * - 后端节点类型：power（电源框）、harness（电源线束）、ground（接地）
 * - 前端 shape：circuit-power（线束电源图元，历史名 circuit-harness）、circuit-ground
 * shape 入参传画布归一化 shape 或原始 item.shape 都能命中。
 */
function isPowerForLayout(shape: string, type: string): boolean {
  const t = type.toLowerCase()
  if (t === 'power' || t === 'harness') return true
  return shape === 'circuit-power' || shape === 'circuit-harness'
}

function isGroundForLayout(shape: string, type: string): boolean {
  return shape === 'circuit-ground' || type.toLowerCase() === 'ground'
}

/** 电源带 / 接地带与中间层的间距（给线号标注留白），以及带内相邻节点的最小间隙 */
const POWER_BAND_GAP = 80
const GROUND_BAND_GAP = 80
const BAND_NODE_GAP = 40

/** 分带处理的条目：左上角坐标 + 尺寸 + 电源/接地标记 */
interface LayoutBandEntry {
  id: string
  x: number
  y: number
  width: number
  height: number
  power: boolean
  ground: boolean
}

/**
 * 电源 / 接地分带（电路图排版惯例，与后端确定性布局的「电源/接地分带」同口径）：
 * 电源节点统一提到中间层上方一条带、接地节点统一压到中间层下方一条带；
 * 带内 y 对齐（电源底边平齐 / 接地顶边平齐，让贴中间层的一侧整齐），
 * x 沿用 dagre 按连线关系算出的横向位置，仅做一维防重叠展开。
 * 中间层（其余节点）坐标不动。原地修改 entries。
 */
function bandPowerGround(entries: LayoutBandEntry[]) {
  const middle = entries.filter((e) => !e.power && !e.ground)
  if (!middle.length) return
  let middleTop = Infinity
  let middleBottom = -Infinity
  for (const e of middle) {
    middleTop = Math.min(middleTop, e.y)
    middleBottom = Math.max(middleBottom, e.y + e.height)
  }
  spreadBand(
    entries.filter((e) => e.power),
    middleTop - POWER_BAND_GAP,
    true,
  )
  spreadBand(
    entries.filter((e) => e.ground),
    middleBottom + GROUND_BAND_GAP,
    false,
  )
}

/** 带内排版：电源按底边对齐到 anchor 上方、接地按顶边对齐到 anchor 下方；x 从左到右防重叠 */
function spreadBand(band: LayoutBandEntry[], anchor: number, topBand: boolean) {
  if (!band.length) return
  band.sort((a, b) => a.x - b.x)
  for (let i = 1; i < band.length; i++) {
    const minX = band[i - 1]!.x + band[i - 1]!.width + BAND_NODE_GAP
    if (band[i]!.x < minX) band[i]!.x = minX
  }
  for (const e of band) {
    e.y = topBand ? anchor - e.height : anchor
  }
}

/** 用 Dagre（纵向 TB）按真实尺寸计算坐标，覆盖模型手排的 position */
function layoutX6Nodes(nodeItems: any[], edgeItems: any[]): Map<string, { x: number; y: number }> {
  // fuse_box 是后端返回的框架节点，保留其自身位置供人工调整，不参与 Dagre 自动重排
  const nodeList = nodeItems.filter(
    (it) => it && !(it.source || it.target || it.from || it.to) && String(it.shape || '') !== 'fuse_box',
  )
  const edgeList = nodeItems
    .filter((it) => it && (it.source || it.target || it.from || it.to))
    .concat(edgeItems)

  const dagre = new DagreLayout({
    type: 'dagre',
    rankdir: 'TB',
    nodesep: 60,
    ranksep: 120,
    begin: [40, 40],
  })
  // 顺带记录电源/接地标记，dagre 排完后做分带（与「自动布局」按钮同一排版口径）
  const bandFlags = new Map<string, { power: boolean; ground: boolean }>()
  dagre.nodes = nodeList
    .filter((it) => it && it.id != null)
    .map((it) => {
      const size = resolveLayoutSize(String(it.shape || 'rect'), it)
      bandFlags.set(String(it.id), {
        power: isPowerForLayout(String(it.shape || ''), String(it.type ?? '')),
        ground: isGroundForLayout(String(it.shape || ''), String(it.type ?? '')),
      })
      return { id: String(it.id), x: 0, y: 0, size: [size.width, size.height] as [number, number] }
    })
  // Dagre 要求每条边的两端都在 nodes 里：手动连到导线上的分支（target 是另一条边的 id）
  // 端点不是节点，直接喂进去会让 dagre 读 undefined.x 抛错。这里只保留「两端都是节点」的边。
  const layoutNodeIds = new Set<string>(dagre.nodes.map((n: any) => String(n.id)))
  dagre.edges = edgeList
    .map((e: any) => ({
      source: terminalId(e.source ?? e.from),
      target: terminalId(e.target ?? e.to),
    }))
    .filter((e: any) => e.source && e.target && layoutNodeIds.has(e.source) && layoutNodeIds.has(e.target))

  const posMap = new Map<string, { x: number; y: number }>()
  let result: any
  try {
    result = dagre.execute()
  } catch {
    // 布局失败不应影响渲染：返回空表 → 各节点沿用自身 position
    return posMap
  }
  // dagre 返回节点中心坐标，换算成左上角
  const entries: LayoutBandEntry[] = []
  for (const n of (result?.nodes || [])) {
    if (n.id != null && n.x != null && n.y != null) {
      const w = Array.isArray(n.size) ? (n.size[0] ?? 160) : 160
      const h = Array.isArray(n.size) ? (n.size[1] ?? 60) : 60
      const flags = bandFlags.get(String(n.id)) ?? { power: false, ground: false }
      entries.push({ id: String(n.id), x: n.x - w / 2, y: n.y - h / 2, width: w, height: h, ...flags })
    }
  }
  // 电源提到最上带、接地压到最下带
  bandPowerGround(entries)
  for (const e of entries) {
    posMap.set(e.id, { x: e.x, y: e.y })
  }
  return posMap
}

/** 电源的节点类型代码（与后端 `CircuitNodeTypeEnum.POWER` 同一口径） */
const POWER_NODE_TYPE = 'power'

/**
 * 后端 nodes[].type → 前端 shape 的映射（节点未带 shape 时兜底）
 * 枚举：component / power / harness / hinge / plugin / ground / partial_component / fuse
 * 同时兼容旧值：node / docking_plugin / hinge_point / fuse_box
 */
const NODE_TYPE_SHAPES: Record<string, string> = {
  component: 'circuit-component',
  /** 电源框不是独立 shape：仍用模块框组件，由 `data.type` 含 power/电源 切灰色主题 */
  power: 'circuit-component',
  /** 电源节点（默认线号 30A/IG1 这类常电 + 点火线）：后端 type=harness 或旧 shape 都归到 circuit-power */
  harness: 'circuit-power',
  partial_component: 'circuit-component-incomplete',
  plugin: 'circuit-terminal',
  ground: 'circuit-ground',
  hinge: 'circle',
  fuse: 'fuse_box',
  node: 'circuit-component',
  docking_plugin: 'circuit-terminal',
  hinge_point: 'circle',
  fuse_box: 'fuse_box',
}

/**
 * 旧 shape 名 → 现名。circuit-harness 在 2026-09-23 改名 circuit-power，
 * 而已存 circuitDiagramJson 里写的仍是旧名，载入时归一化、保存后自然写新名。
 */
const LEGACY_SHAPE_ALIASES: Record<string, string> = {
  'circuit-harness': 'circuit-power',
}

/** 已注册的 Vue 形状节点 */
const VUE_SHAPES = new Set([
  'circuit-component',
  'circuit-component-incomplete',
  'fuse_box',
  'circuit-ground',
  'circuit-terminal',
  'circuit-twisted',
  'circuit-relay',
  'circuit-power',
  // 元件插头（10-16 补）：此前白名单漏了它 → 画布上回落成 rect 兜底、导出侧却有
  // buildElementPlugSvg ——「画布不画、导出画」，且保存后 shape 被写成 rect 直接丢形状。
  // 「调整朝向」功能依赖本组件渲染（朝向在 ElementPlugNode 里落图），一并修复。
  'circuit-element-plug',
])

/** 判断 shape 是否为已注册的 Vue 节点（含保险丝系列 fuse_*） */
function isVueShape(shape: string) {
  return VUE_SHAPES.has(shape) || shape.startsWith('fuse_')
}

/** 后端确定性布局的标记值（X6 JSON 顶层 `layout` 字段） */
const LAYOUT_DETERMINISTIC = 'deterministic'

/**
 * 当前画布数据的坐标系来源（后端 JSON 顶层 `layout`），空串表示"无标记"。
 *
 * 标记为 `deterministic` 时坐标由后端算好，前端不得再自动重排；
 * 保存画布时要把它原样带回去 —— `graph.toJSON()` 只序列化 cells，
 * 不带上这个标记的话「保存 → 重新打开」会退回 Dagre 重算，把后端坐标覆盖掉。
 */
let backendLayout = ''

/**
 * 后端坐标契约版本（JSON 顶层 `layoutVersion`，可选；当前为 2）。
 *
 * 见 `docs/frontend-contract.md`（后端仓库）：前端按版本号做渐进升级，
 * **保存时必须原样带回** —— 丢了就无法判断这份坐标是按哪一版契约算出来的。
 * 只认有限数字，其余（缺失 / 字符串 / 畸形值）按「没有版本标记」处理。
 */
let backendLayoutVersion: number | null = null

/**
 * 手动缩放记录：`<节点id>` → `[宽, 高]`。
 *
 * 后端确定性布局引擎会把每个节点的尺寸算好并写进 `nodes[].size`（自适应加宽），
 * 用户也可以用 Transform 插件把模块节点拖大。约定「自适应只当初始值」：
 * 用户拖过的节点，其尺寸在「重新生成」时必须被保留，而不是被引擎重算覆盖掉。
 * 这里记下的就是这些被手拖过的节点，保存时会原样带进顶层 `manualSizes`，
 * 后端读到后会跳过这些节点自身的尺寸计算。仅作为"初始值"标记，不参与排版。
 */
let manualSizes: Record<string, [number, number]> = {}

/** 连接桩定义索引：`<节点id>|<端口id>` → 定义文本（来自导线 lineAttribute.definition） */
let portDefinitionIndex = new Map<string, string>()

/**
 * 本轮渲染中「导线实际引用了哪些端口」：`<节点id>` → `Set<端口id>`。
 *
 * <p>只在 {@link renderCells} 里按入图数据扫一遍后填充，渲染结束即清空。
 *
 * <p>用途：电源节点（`circuit-power`）的连接桩是**按线号重建**的，一旦存盘里的端口
 * id 与导线引用的 id 对不上（后端重新生成图、历史版本改过名、端口被部分保存…），
 * 导线就会指向一个不存在的端口 —— X6 只能把端点退化到节点边界，
 * 画面表现就是「保存前明明连着，重新进入就没连上」。
 * 所以重建端口时以这个集合兜底：**导线引用到的 id 必须存在**。
 */
let edgePortRefs: Map<string, Set<string>> | null = null

/**
 * 连接桩「邻居坐标」索引：`<节点id>|<端口id>` → 该端口所连邻居的交叉轴坐标。
 *
 * <p>用途：把同一条边上的多个端口**按各自目标的实际位置排序**，再交给 X6 沿边均分。
 *
 * <p>X6 对同一 position 分组的端口是按 `ports.items` 的**数组顺序**平均铺在该边上的
 * （`ratio = (index + 0.5) / length`）。若端口顺序与「目标在另一侧的左右/上下顺序」不一致，
 * 就会出现用户截图里的现象：左边端口连右边目标、右边端口连左边目标 —— 两根线在中间
 * 相向而行，横段几乎贴在同一条通道上，看上去就是一团乱麻。
 *
 * <p>把端口按邻居坐标**升序**排好再均分，交叉即被拉平成并行：靠左的端口接靠左的目标，
 * Z 形横段自然嵌套不再重叠。这是纯排序改动，不改坐标、不改路由规则，零风险回退。
 *
 * <p>键值为 null / 缺失时该端口保持相对次序排在同侧末尾（稳定排序）。
 */
let portNeighborOrderIndex = new Map<string, number>()

/** 从边数据中收集连接桩定义（兼容 definition / data.definition / lineAttribute.definition 三种写法） */
function buildPortDefinitionIndex(items: any[]): Map<string, string> {
  const index = new Map<string, string>()
  for (const item of items) {
    if (!item || (!(item.source || item.from) && !(item.target || item.to))) continue
    const definition = String(
      item.definition ?? item.data?.definition ?? item.lineAttribute?.definition ?? '',
    ).trim()
    if (!definition) continue
    for (const endpoint of [item.source ?? item.from, item.target ?? item.to]) {
      const cell = typeof endpoint === 'string' ? endpoint : endpoint?.cell
      const port = typeof endpoint === 'string' ? '' : endpoint?.port
      if (!cell || !port) continue
      index.set(`${cell}|${port}`, definition)
    }
  }
  return index
}

/**
 * 从节点 + 边数据建立「端口 → 邻居交叉轴坐标」索引。
 *
 * <p>「交叉轴」按端口所在边取：上/下边的端口沿 x 轴均分 → 用邻居的 **x**；
 * 左/右边的端口沿 y 轴均分 → 用邻居的 **y**。邻居取另一端节点/插件的**中心坐标**，
 * 与其几何朝向一致（与后端 {@code refinePortGroups} 用邻居中心定向同一口径）。
 *
 * @param items 节点与边的混合列表（顺序无关，内部按需分流）
 */
function buildPortNeighborOrderIndex(items: any[]): Map<string, number> {
  const index = new Map<string, number>()
  const nodePos = new Map<string, { x: number; y: number; w: number; h: number }>()
  for (const item of items) {
    if (!item || item.source || item.target || item.from || item.to) continue
    const id = item.id != null ? String(item.id) : ''
    if (!id) continue
    const p = item.position || {}
    const size = item.size || {}
    nodePos.set(id, {
      x: Number(p.x ?? 0),
      y: Number(p.y ?? 0),
      w: Number(size.width ?? item.width ?? 0),
      h: Number(size.height ?? item.height ?? 0),
    })
  }
  const centerOf = (cellId: string): { x: number; y: number } | null => {
    const n = nodePos.get(cellId)
    if (!n) return null
    return { x: n.x + n.w / 2, y: n.y + n.h / 2 }
  }
  for (const item of items) {
    if (!item || (!(item.source || item.from) && !(item.target || item.to))) continue
    const ends = [item.source ?? item.from, item.target ?? item.to]
    for (let i = 0; i < 2; i++) {
      const self = ends[i]
      const other = ends[1 - i]
      const selfCell = typeof self === 'string' ? self : self?.cell
      const selfPort = typeof self === 'string' ? '' : self?.port
      const otherCell = typeof other === 'string' ? other : other?.cell
      if (!selfCell || !selfPort || !otherCell) continue
      const c = centerOf(String(otherCell))
      if (!c) continue
      const port = String(selfPort)
      const key = `${selfCell}|${port}`
      // 端口所属分组此刻不可知（这里只有端口 id），故两个轴都记：`#x` / `#y`。
      // 排序时再按 group 决定取哪一轴（上/下边用 `#x`，左/右边用 `#y`）。
      // 多根线共用同一端口（罕见）时取最先出现的邻居，保证确定性。
      if (!index.has(`${key}#x`)) {
        index.set(`${key}#x`, c.x)
        index.set(`${key}#y`, c.y)
      }
    }
  }
  return index
}

/**
 * 把节点端口按「各自邻居在所选轴向的坐标」升序排列，同组内稳定排序。
 *
 * <p>只做**顺序**调整，不改端口 id / 分组 / 属性；上/下边按邻居 x 排，左/右边按邻居 y 排。
 * 无邻居信息（自由端口）的端口排在同侧末尾，保持其原始相对次序。
 */
function orderPortItemsForNode(item: any): any[] {
  const items: any[] = Array.isArray(item?.ports?.items) ? item.ports.items : []
  // 后端联合布局已给出针脚位置；加载时保留顺序，避免重新等分破坏线路对齐。
  if (items.some((port) => port.args && typeof port.args === 'object')) return items
  if (items.length < 2 || portNeighborOrderIndex.size === 0) return items
  const nodeId = String(item?.id ?? '')
  if (!nodeId) return items
  // 同组内排序：分组键取 group（缺省 bottom，与渲染兜底一致）
  const groupOf = (p: any) => String(p?.group || 'bottom')
  const horizontalSide = (g: string) => g === 'left' || g === 'right'
  const keyOf = (p: any, idx: number): [number, number] => {
    const g = groupOf(p)
    const axis = horizontalSide(g) ? 'y' : 'x'
    const raw = portNeighborOrderIndex.get(`${nodeId}|${String(p?.id ?? '')}#${axis}`)
    // 无邻居信息 → 用 +Infinity 排到末尾（Number.MAX_SAFE_INTEGER 保稳定）
    return [raw === undefined ? Number.MAX_SAFE_INTEGER : raw, idx]
  }
  // 先按分组聚拢（保持分组首次出现的顺序），再在组内按坐标升序
  const groupOrder: string[] = []
  const buckets = new Map<string, Array<{ p: any; idx: number }>>()
  items.forEach((p, idx) => {
    const g = groupOf(p)
    if (!buckets.has(g)) {
      buckets.set(g, [])
      groupOrder.push(g)
    }
    buckets.get(g)!.push({ p, idx })
  })
  const out: any[] = []
  for (const g of groupOrder) {
    const bucket = buckets.get(g)!
    bucket.sort((a, b) => {
      const [ka, ia] = keyOf(a.p, a.idx)
      const [kb, ib] = keyOf(b.p, b.idx)
      return ka !== kb ? ka - kb : ia - ib
    })
    for (const e of bucket) out.push(e.p)
  }
  return out
}
function addX6Node(item: any, index = 0, overridePos?: { x: number; y: number }): boolean {
  if (!graph || !item) {
    return false
  }
  // 过滤旧版自动生成的装饰节点（插件组标识 / 保险丝盒框），避免残留数据以普通节点显示
  const rawId = String(item.id ?? '')
  if (rawId.startsWith('__plug_label_') || rawId.startsWith('__fuse_box__')) return false
  const shape = String(item.shape || NODE_TYPE_SHAPES[String(item.type || '').toLowerCase()] || 'rect')
  const pos = overridePos || item.position || { x: 0, y: 0 }
  // 历史数据中的 circuit-connector 即绞接点，统一按原生 circle 渲染；shape 直接写成类型枚举值时一并归一化
  const resolvedShape = shape === 'circuit-connector' ? 'circle' : NODE_TYPE_SHAPES[shape] || shape
  // 旧图里的 circuit-harness 等历史 shape 名按别名表归一（保存后自然写成新名）
  const effectiveShape = LEGACY_SHAPE_ALIASES[resolvedShape] ?? resolvedShape
  // 尺寸解析统一走 resolveLayoutSize：绞接点固定 8×8；对接插件 / 接地 / 继电器等标准尺寸形状忽略存图旧值；
  // 其余形状维持「存图优先、SHAPE_SIZES 兜底」
  const size = resolveLayoutSize(effectiveShape, item)
  const nodeId = item.id || `node-${index}`
  const data = item.data || {}

  const config: any = {
    id: nodeId,
    x: pos.x,
    y: pos.y,
    width: size.width,
    height: size.height,
    // 保险丝盒是「底板」：显式压到最底层（0），其余节点统一在 1。
    // X6 默认按插入顺序自增 zIndex，盒若排在元件之后就会盖住摆在它内部的保险丝 / 继电器。
    // 所有非盒节点共用 1 → 彼此相对顺序仍由插入顺序决定（与改动前一致），
    // 而导线是后加的、自动取 max+1 = 2 → 依旧压在节点之上，连线不会被节点遮住。
    zIndex: effectiveShape === 'fuse_box' ? 0 : 1,
    data: {
      ...data,
      // 将顶层字段也注入 data，供 Vue 组件通过 props 读取
      id: nodeId,
      // 线束图元整体就是电源（默认线号 30A/30B/IG1 这类常电 + 点火线）：显式落 type=power，
      // 保存后后端按「电源」边界识别；shape=circuit-power 与 data.type=power 同时成立。
      type:
        effectiveShape === 'circuit-power'
          ? POWER_NODE_TYPE
          : (data.type ?? (typeof item.type === 'string' ? item.type : undefined)),
      label: item.label ?? data.label ?? data.name ?? nodeId,
      name: item.label ?? data.name ?? data.label ?? nodeId,
      componentNumber: data.componentNumber ?? '',
      pinNumber: data.pinNumber ?? '',
    },
  }

  // 绞接点：原生 X6 实心圆，无端口；圆点右侧标注绞接点编号。
  // 后端下发 label = 原始 nodeNo 去掉 `_序号` 后缀，所以按 pin 拆出的多个圆点显示同一个编号
  // （它们本就是同一个绞接点）。历史数据没有 label 时不画文字，保持原来的纯圆点。
  if (effectiveShape === 'circle') {
    config.shape = 'circle'
    // 实心圆色取官方符号库 sym-splice-dot（#221714）
    config.attrs = { circle: { fill: '#221714', stroke: '#221714' } }
    const code = typeof item.label === 'string' ? item.label.trim() : ''
    if (code) {
      config.attrs.label = {
        text: code,
        // refX 相对节点包围盒左上角（X6 ref 属性语义：正值=包围盒左坐标）。
        // 实心圆直径 20（半径 10），右边缘在 x=20；原 16 使文字起点落在圆内被黑圆遮挡。
        // 改 22 让文字左缘越过圆右边缘（x=20）留 2px 间隙，整体移到圆外。
        // ⚠️ 这个值必须与后端 LayoutConstants.HINGE_LABEL_OFFSET 一致：
        //    后端按它预算「编号占多宽」来决定相邻圆点间距，两边不同步就会重新叠字。
        refX: 22,
        // refY 同理是包围盒高度的比例：0.1 → 文字垂直中心落在 y=2（节点中心是 y=10）。
        // 往上挪 8px 是关键：导线接在圆点的**边界中点**上（上下口在 x=中心、左右口在 y=中心），
        // 于是「右上方」是唯一不会被任何导线穿过的方位。
        // 仍居中的话，从圆点左右两侧出去的横线正好从文字腰部划过（用户截图里的 SP_IGB03）。
        refY: 0.1,
        textAnchor: 'start',
        textVerticalAnchor: 'middle',
        fontSize: 9,
        fill: '#222222',
        // 白色描边光晕：即便文字与圆发生轻微重叠，圆也不会盖住字形
        paintOrder: 'stroke',
        stroke: '#ffffff',
        strokeWidth: 2.4,
        strokeLinejoin: 'round',
      }
    }
    /**
     * 方向性端口（后端 2026-09-17 起下发）：每根导线按来向分到 top/right/bottom/left，
     * 同方向的多个端口由 X6 沿该边自动均分 —— 这样多根线不再全锚到圆点周边的同一点。
     * 端口本体用 {@link HINGE_PORT_GROUPS} 渲染成不可见，只当路由锚点用。
     *
     * ⚠️ 必须在这里挂：本分支末尾就 return 了，走不到下面通用的端口处理块。
     */
    const hingePortItems = Array.isArray(item.ports?.items) ? item.ports!.items : []
    if (hingePortItems.length) {
      config.ports = {
        groups: HINGE_PORT_GROUPS,
        items: hingePortItems.map((port: any, idx: number) => ({
          id: String(port?.id ?? `hinge-${idx + 1}`),
          group: String(port?.group || 'bottom'),
        })),
      }
    }
    graph.addNode(config)
    return true
  }

  // 优先使用已注册的 Vue 形状节点
  if (isVueShape(effectiveShape)) {
    config.shape = effectiveShape
  } else if (item.attrs && (item.attrs.body || item.attrs.label)) {
    // 后端自带完整 attrs 的兜底方案
    config.shape = 'rect'
    config.attrs = item.attrs
  } else {
    // 未知形状：使用默认矩形样式
    config.shape = 'rect'
    const subText = buildSubText(data, item.ports?.items)
    const label = config.data.label
    config.attrs = {
      body: { fill: '#ffffff', stroke: '#8aa2c8', strokeWidth: 1.2, rx: 4, ry: 4 },
      label: {
        text: subText ? `${label}\n${subText}` : label,
        refX: 0.5,
        refY: 0.5,
        textAnchor: 'middle',
        textVerticalAnchor: 'middle',
        fontSize: 11,
        fontWeight: 600,
        fill: '#1b2a44',
      },
    }
  }

  // 电源节点不走通用分支：它的连接桩完全由线号派生（见下面 circuit-power 分支），
  // 后端出图的端口不带 args（X6PortItem 只有 id/group/definition/pinNo），
  // 走通用分支会把桩位算丢（百分比缺参 → 堆在节点角上），导线看着就没连到节点上。
  if (item.ports?.items?.length && effectiveShape !== 'circuit-power') {
    // 同侧端口按「各自目标的位置」排序后再交给 X6 均分：交叉连线被拉平成并行，
    // 中间横段不再重叠成一团（见 orderPortItemsForNode 注释）。
    // 排序只改数组顺序，不改端口 id/分组/属性，因此端口标签、定向、去重全部不受影响。
    const portItems: any[] = orderPortItemsForNode(item)
    const isRelay = effectiveShape === 'circuit-relay'
    const isTerminal = effectiveShape === 'circuit-terminal'
    /**
     * 接地符号：连接桩同样不出文字。
     * 接地符号本身只有 19.476×6.068（还要画符号 + 名称），桩位标签会直接压在符号或名称上；
     * 接地的语义靠符号本身表达即可，不需要针脚号/定义（2026-09-17 用户要求）。
     */
    const isGround = effectiveShape === 'circuit-ground'
    /**
     * 绞接点（8×8 黑色圆点）：后端现在会按「导线的来向」下发方向性端口
     * （top/right/bottom/left，同方向的多个端口由 X6 沿该边自动均分），解决多根线
     * 全锚到圆点周边一点、折弯挤成一团的问题。
     * 但这些端口**只是路由锚点，不能看见** —— 圆点周围再画 4~5 个白色小圈会更乱。
     * 所以这里把它们渲染成不可见（r:0、无描边无填充），锚点位置仍由分组的 position 决定。
     */
    const isHinge = effectiveShape === 'circle'
    /**
     * 模块框（主模块 / 非完整模块）：连接桩渲染为 **mini 元件插头**（2026-10-16 用户要求：
     * 引线端朝外迎着导线、圆头端朝模块框，见 modulePlugPorts.ts）。与绞接点/对接插件一样
     * 在载入时**强制覆盖** groups —— 圆环时代保存的老图同样整体替换，全量生效。
     */
    const isModuleShape = isModulePlugShape(effectiveShape)
    /**
     * 对接插件的引脚号 —— **只画在插件本体内部，不写在连接桩上**。
     * 后端会把「一个插件对」按 pin 拆成多个连接桩（id 形如 `CN08《IP69_7`）。
     *
     * 取值顺序：画布持久化的 `data.pinNumber`（我们自己回填并随画布存盘）→
     * 本次后端给的 `ports[].pinNo`。**不能用端口 id**：端口 id 带去重序号
     * （`CN08-1_1`），直接展示会让人以为引脚号是 `CN08-1_1`。
     */
    const terminalPinNo = isTerminal
      ? String(config.data.pinNumber || item.ports.items[0]?.pinNo || '').trim()
      : ''
    if (terminalPinNo) {
      // 回填后 svg-export 的 buildTerminalSvg 会把它画在插件外壳内
      config.data.pinNumber = terminalPinNo
    }
    /**
     * 连接桩是否显示编号文字。
     *
     * 对接插件**一律不显示** —— 引脚号已画在插件本体内部（svg-export 的
     * buildTerminalSvg 同样如此），连接桩上再写一遍既重复又与符号挤在一起；
     * 新建节点走的 `buildPalettePorts()` 也是同一口径（`showLabel = shape !== 'circuit-terminal'`）。
     *
     * 继电器（引脚号在符号内）、线束（线号在导线左端）、接地（符号太小，出字会压符号）
     * 同样不出字，其余形状正常显示。
     */
    const showPortLabel =
      !isTerminal && effectiveShape !== 'circuit-power' && !isRelay && !isGround && !isHinge
    /**
     * 继电器：连接桩位置由符号固定（引脚引线 × 外框交点），先把后端端口落到交点上 ——
     * ① id 就是引脚号的直接占位；② 其余按端口声明的方向依次落到该侧尚空的交点，
     * 兼容历史数据里 id 为 "1"/"2" 的情况，避免端口回到「边框正中」。
     */
    const relayPinOf = new Map<any, string>()
    const usedRelayPins = new Set<string>()
    if (isRelay) {
      for (const port of portItems) {
        const id = port?.id != null ? String(port.id) : ''
        if (RELAY_PIN_ANCHORS[id] && !usedRelayPins.has(id)) {
          usedRelayPins.add(id)
          relayPinOf.set(port, id)
        }
      }
      for (const port of portItems) {
        if (relayPinOf.has(port)) continue
        // 先按端口声明方向找该侧空位，找不到再退到任意空位（端口 id 被改过等异常数据）
        const free =
          (RELAY_PINS_BY_SIDE[String(port?.group || '')] || []).find(
            (pin) => !usedRelayPins.has(pin),
          ) ?? RELAY_PIN_ORDER.find((pin) => !usedRelayPins.has(pin))
        if (free) {
          usedRelayPins.add(free)
          relayPinOf.set(port, free)
        }
      }
    }
    // 去重端口 ID：保证 X6 要求的全局唯一，避免相同/缺失 id 触发 "Duplicitied port id"
    const seenCounts = new Map<string, number>()
    const usedIds = new Set<string>()
    const dedupedItems: any[] = portItems.map((port: any, idx: number) => {
      const rawId = port.id != null ? String(port.id) : ''
      const count = seenCounts.get(rawId) ?? 0
      // 基础 id 为空，或该 id 已出现过（即使 group 相同），用序号生成唯一 id
      let portId = rawId && count === 0 ? rawId : `${rawId || 'port'}-${idx + 1}`
      // 兜底：极端情况下仍发生碰撞时追加计数，确保绝对唯一
      if (usedIds.has(portId)) {
        portId = `${rawId || 'port'}-${idx + 1}-${count + 1}`
      }
      usedIds.add(portId)
      seenCounts.set(rawId, count + 1)
      // 连接桩定义（来自 wires[].lineAttribute.definition）：优先显示在该连接桩上
      const definition = String(
        port.definition ?? port.data?.definition ?? portDefinitionIndex.get(`${nodeId}|${rawId}`) ?? '',
      ).trim()
      // 框外标签 = 连接桩编号。对接插件用引脚号（端口 id 上的去重序号不属于编号的一部分），
      // 其余形状沿用端口 id。
      const labelText = showPortLabel ? terminalPinNo || rawId : ''
      // 继电器端口改挂 relayPort 分组，args 即该引脚「引线 × 外框」交点
      const relayAnchor =
        isRelay && relayPinOf.has(port) ? RELAY_PIN_ANCHORS[relayPinOf.get(port)!] : undefined
      // 未落到交点的端口不能留在 relayPort 分组（该分组靠 args 定位），退回默认方向
      const group = relayAnchor
        ? RELAY_PORT_GROUP_NAME
        : port.group && port.group !== RELAY_PORT_GROUP_NAME
          ? port.group
          : 'bottom'
      // 绝对定位分组（继电器 / 线束 / 模块框插头）必须带 args，否则端口会落到 (0,0)：
      // 继电器用交点锚点覆盖，线束保留持久化里的原始 args（每根线左右两端的百分比桩位），
      // 模块框插头保留拖动过的沿线坐标（上/下边 x、左/右边 y；见 modulePlugPortAnchor）。
      const savedPortAnchor =
        port.args && typeof port.args === 'object' ? port.args : undefined
      const anchor =
        relayAnchor ||
        (group === HARNESS_PORT_GROUP_NAME && port.args && typeof port.args === 'object'
          ? port.args
          : undefined) ||
        savedPortAnchor
      return {
        id: portId,
        group,
        ...(anchor ? { args: anchor } : {}),
        data: definition ? { ...(port.data || {}), definition } : port.data,
        attrs: {
          ...(port.attrs || {}),
          label: { ...(port.attrs?.label || {}), text: labelText },
          // 框内标签 = 针脚定义（definition）。继电器（引脚号在符号内）、
          // 对接插件、接地、绞接点（连接桩不显示文字）都不写，无定义时留空
          defLabel: {
            ...(port.attrs?.defLabel || {}),
            text: isRelay || isTerminal || isGround || isHinge ? '' : definition,
          },
        },
      }
    })
    // 继电器补齐后端未提供的引脚，保证 4 个交点（85/30 上、86/87 下）都有连接桩
    if (isRelay) {
      for (const pin of RELAY_PIN_ORDER) {
        if (usedRelayPins.has(pin)) continue
        usedRelayPins.add(pin)
        dedupedItems.push({ id: pin, group: RELAY_PORT_GROUP_NAME, args: RELAY_PIN_ANCHORS[pin] })
      }
    }
    /**
     * 端口分组选择（按覆盖优先级）：继电器（保留数据里的组 + 强制挂 relayPort）、
     * 绞接点、对接插件、模块框均为**强制覆盖**（老图里保存的旧样式同样被替换）；
     * 其余形状沿用数据里的 groups（后端/调色板写入），缺省回落 PORT_GROUPS。
     */
    let portGroups: Record<string, any>
    if (isRelay) {
      portGroups = { ...(item.ports.groups || PORT_GROUPS), [RELAY_PORT_GROUP_NAME]: RELAY_PORT_GROUP }
    } else if (isHinge) {
      portGroups = HINGE_PORT_GROUPS
    } else if (isTerminal) {
      portGroups = TERMINAL_PORT_GROUPS
    } else if (isModuleShape) {
      portGroups = MODULE_PLUG_PORT_GROUPS
    } else {
      portGroups = item.ports.groups || PORT_GROUPS
    }
    config.ports = { groups: portGroups, items: dedupedItems }
  } else if (effectiveShape === 'circuit-relay') {
    // 继电器：连接桩固定在引脚引线与外框边框的 4 个交点（85/30 在上，86/87 在下）
    config.ports = {
      groups: { [RELAY_PORT_GROUP_NAME]: RELAY_PORT_GROUP },
      items: buildRelayPortItems(),
    }
  } else if (effectiveShape === 'circuit-power') {
    // 线束：每根导线左右两端各一个连接桩（位置落在该行线的两端）。
    // ⚠️ 端口**几何**（分组 + 百分比桩位）必须按线号重算，不能沿用存盘值：
    //   后端出图的端口不带 args（X6PortItem 只有 id/group/definition/pinNo）、
    //   groups 里也没有 harnessPort 定义 —— 沿用会把桩位算丢（所有桩堆到节点角上
    //   甚至算成 NaN），连到电源上的导线重开后就看着"没连上"。
    // **id 与顺序保留存盘值**（导线端点靠 id 引用，属性面板改过名也靠它），
    //   只把 group 归一成 harnessPort、args 按行号重算；用户拖端口调过的行位
    //   （args/y）优先保留。
    //
    // ⚠️ 但「保留存盘 id」有个致命前提：**存盘里的 id 必须和导线引用的 id 对得上**。
    //   用户的图可能被后端重新生成过（端口按新规则重排/改名），也可能存盘只留下
    //   一部分端口 —— 这时导线会指向不存在的端口，X6 只能把端点退化到节点边界，
    //   画面表现就是「保存前明明连着，重新进入就没连上」。
    //   所以最终端口集合 = 按线号派生的完整集合（L1/R1…Ln/Rn）
    //                   ∪ 存盘里**仍被导线引用**的历史 id（改名/外部命名）
    //                   ∪ 导线引用到、但以上都没有的 id（按行号兜底补一个）
    //   只补「确实被引用」的，避免画布上凭空多出一排没人用的圆圈。
    const labels: string[] = Array.isArray(data.labels) && data.labels.length ? data.labels : [...HARNESS_DEFAULT_LABELS]
    const savedPorts: any[] = Array.isArray(item.ports?.items) ? item.ports!.items : []
    const referenced = edgePortRefs?.get(String(item.id)) ?? null
    /** 从 `L3` / `R5` 这类 id 反推桩位；不认识的命名返回 null */
    const anchorOfId = (id: string) => {
      const m = /^([LR])(\d+)$/.exec(id)
      if (!m) return null
      const row = Math.min(Number(m[2]) - 1, labels.length - 1)
      return harnessAnchor(row, labels.length, m[1] === 'L' ? 'left' : 'right')
    }
    /** 存盘端口的 args.y 优先（用户手动拖过行位），其余按行号重算 */
    const argsFor = (id: string, saved: any) => {
      const base = anchorOfId(id) ?? (saved?.args && typeof saved.args === 'object' ? saved.args : null)
      const savedY = saved?.args && typeof saved.args === 'object' ? saved.args.y : undefined
      if (!base) return { x: '0%', y: '50%' }
      return savedY != null ? { ...base, y: savedY } : base
    }

    const savedById = new Map<string, any>()
    for (const s of savedPorts) {
      const id = s?.id != null ? String(s.id) : ''
      if (id && !savedById.has(id)) savedById.set(id, s)
    }

    const items: any[] = []
    const seenIds = new Set<string>()
    const pushItem = (id: string, saved: any) => {
      if (seenIds.has(id)) return
      seenIds.add(id)
      // 直接展开 saved：spread undefined/null 是安全的，不需要 `|| {}` 兜底
      items.push({ ...saved, id, group: HARNESS_PORT_GROUP_NAME, args: argsFor(id, saved) })
    }

    // 以存盘为准的情况：端口数量足够，说明这份数据是完整的（用户手工连线保存的图
    // 就是这个形态）—— 此时不额外派生，保持原有 id 与顺序不变。
    //
    // ⚠️ 不能要求 id 必须匹配 L{n}/R{n}：属性面板支持改连接桩 id，
    // 用户改过名的端口如果因为「命名不标准」被判成不完整，就会被整批丢弃。
    const savedIsComplete = savedPorts.length >= labels.length * 2

    if (savedIsComplete) {
      for (const s of savedPorts) pushItem(String(s.id), s)
      // 导线引用到、但存盘里没有的 id（例如某一行被删过端口）：按行号补回来，否则导线必断
      if (referenced) {
        for (const id of referenced) {
          if (!seenIds.has(id) && anchorOfId(id)) pushItem(id, null)
        }
      }
    } else {
      // 存盘端口不完整 / 命名不是 L*-R*：以「按线号派生」的完整集合为骨架，
      // 存盘里同名的沿用其 args.y；存盘里另有名字、且确实被导线引用的历史端口一并保留。
      for (const base of buildHarnessPortItems(labels)) {
        const got = savedById.get(base.id)
        savedById.delete(base.id)
        pushItem(base.id, got ?? null)
      }
      for (const [id, s] of savedById) {
        if (referenced?.has(id)) pushItem(id, s)
      }
      if (referenced) {
        for (const id of referenced) {
          if (!seenIds.has(id) && anchorOfId(id)) pushItem(id, null)
        }
      }
    }

    // 导线引用了某个端口、但上面都没补上（id 不是 L/R 命名，无从推断位置）：
    // 至少给一个显式告警，避免又变成"静默断开"。
    if (referenced) {
      for (const id of referenced) {
        if (!seenIds.has(id)) {
          console.warn(
            `[circuit-power] 节点 ${item.id} 的导线引用了端口 "${id}"，但存盘数据里没有这个端口，` +
              `且 id 不符合 L{n}/R{n} 命名，无法自动补齐 —— 该导线会退化到节点边界。`,
            { labels, savedPortIds: [...savedById.keys()] },
          )
        }
      }
    }

    config.ports = {
      groups: { ...PORT_GROUPS, [HARNESS_PORT_GROUP_NAME]: createHarnessPortGroup(PORT_MARKUP, PORT_LABEL_ATTRS) },
      items,
    }
  } else if (effectiveShape === 'circuit-element-plug') {
    // 元件插头：只在轴向两端留连接桩（接入端 = 圆头端、自由端 = 平端），侧边不开口 ——
    // 设计图里导线只从圆头端进出。朝向取 data.orientation，与「调整朝向」重建端口的口径同源。
    const orientation = elementPlugOrientationOf(data)
    config.ports = {
      groups: PORT_GROUPS,
      items: [ELEMENT_PLUG_LEAD_GROUP[orientation], ELEMENT_PLUG_BASE_GROUP[orientation]].map(
        (group) => ({ id: `${nodeId}-${group}`, group }),
      ),
    }
  } else {
    // 默认为节点添加连接桩，支持手动连线；对接插件仅允许上/下两个方向
    const isTerminalShape = effectiveShape === 'circuit-terminal'
    // 模块框 / 保险丝盒连接桩 = mini 元件插头（MODULE_PLUG_PORT_GROUPS），与 circuit-component 一致
    const isModuleShapeDefault = isModulePlugShape(effectiveShape)
    const defaultGroups = isTerminalShape ? ['top', 'bottom'] : ['top', 'bottom', 'left', 'right']
    // 对接插件不画连接桩圆点（TERMINAL_PORT_GROUPS）；模块框连接桩 = mini 插头（MODULE_PLUG_PORT_GROUPS）；
    // 其余形状照旧显示圆环
    let defaultPortGroups: Record<string, any> = PORT_GROUPS
    if (isTerminalShape) defaultPortGroups = TERMINAL_PORT_GROUPS
    else if (isModuleShapeDefault) defaultPortGroups = MODULE_PLUG_PORT_GROUPS
    config.ports = {
      groups: defaultPortGroups,
      items: defaultGroups.map((group) => ({ id: `${nodeId}-${group}`, group })),
    }
  }

  graph.addNode(config)
  return true
}

/** 从节点 data / 端口信息中提取副标题（元件编号 · 引脚） */
function buildSubText(data: any, portItems?: any[]): string {
  const code = data.componentNumber || ''
  const pin =
    data.pinNumber || (Array.isArray(portItems) && portItems[0]?.id ? String(portItems[0].id) : '')
  return [code, pin].filter(Boolean).join(' · ')
}

function normalizeEndpoint(endpoint: any): any {
  if (endpoint == null) {
    return undefined
  }
  if (typeof endpoint === 'string') {
    return { cell: endpoint }
  }
  // 自由点端点（不挂在任何 cell 上，例如线束横线的两端）：必须保留坐标，
  // 否则会被当成空 cell 丢掉、重载后线就没了。
  if (endpoint.cell == null && endpoint.x != null && endpoint.y != null) {
    return { x: endpoint.x, y: endpoint.y }
  }
  if (endpoint.cell == null) {
    return undefined
  }
  /**
   * 挂在 cell 上的端点：**整体保留**，不能只取 `{ cell, port }`。
   *
   * 端点除了 cell/port 还可能带：
   * - `anchor`：接到另一条导线上时的落点（`harnessAttachRatio` 记的是比例），
   *   丢掉它 → 重新打开这张图时导线会回到目标导线的**中点**，
   *   用户「移动好位置→保存→重新进入又变回去」就是这么来的；
   * - `x` / `y`、`magnet` / `selector`：端点吸附点等附加信息，同理需要原样带回。
   */
  return { ...endpoint }
}

/**
 * 绞接点串联线在后端出图 JSON 里的颜色 —— 与后端 `CircuitLayoutEngine.COLOR_SERIAL` 同值。
 * 仅作识别兜底用；串联线的规范识别见 {@link isSerialLinkEdge}（按端点结构，不按颜色）。
 */
const COLOR_SERIAL_LINK = '#999999'

/**
 * 绞接点相互连接导线（串联线）的画布渲染色：黑色。
 * 绞接点圆点本身是近黑实心（sym-splice-dot #221714），串联线原来是灰色 #999999，
 * 圆点与连线颜色不一致（2026-10 用户反馈「绞接点相互连接的导线改为黑色」）。
 *
 * ⚠️ 不能按「黑色」反推串联线：后端还会给无颜色标注的普通转接导线下发 #000000
 * （绞接点 → 端子/保险丝盒），按颜色认会把它们的线宽/层级一并改掉。
 */
const COLOR_SERIAL_LINK_RENDER = '#000000'

/**
 * 待抬层的绞接点串联线（本轮渲染时收集，全部加完后统一抬到最顶层，见 raiseSerialLinks）。
 *
 * ⚠️ 这里**不能**用固定 zIndex：X6 的 `prepareCell` 会给每个未指定 zIndex 的 cell 分配
 * `maxZIndex + 1`。也就是说节点/导线越多、后加入的导线 zIndex 越高，
 * 一个写死的固定值（实测 20）会落到普通导线之下，串联线照样被盖住。
 * 必须在所有 cell 加完之后取 `graph.getMaxZIndex() + 1` 才能稳定压在最上层。
 */
const serialLinkQueue: any[] = []

/**
 * 把绞接点串联线抬到所有 cell 之上。
 *
 * 背景（2026-09-17 用户反馈「拆分后的绞接点应该连接在一起」）：其实一直连着的，
 * 但这条线只有 20px 圆点之间的短短一段，而并行经过的彩色导线（双色主边 3px）
 * 会把它整段盖住，于是看起来两个圆点毫无关系。后端已把线宽由 1px 加到 3px，
 * 前端再把层级抬起来，才算真正「看得见」。
 */
function raiseSerialLinks() {
  if (!graph) {
    return
  }
  for (const edge of serialLinkQueue) {
    // toFront() 内部就是 setZIndex(model.getMaxZIndex() + 1)。
    // 注意 getMaxZIndex() 只在 Model 上，Graph 上没有这个方法（写成 graph.getMaxZIndex() 会抛错、画布整块空白）。
    edge.toFront()
  }
  serialLinkQueue.length = 0
}

/**
 * 两端都接在绞接点圆点（shape=circle）上的导线 = 绞接点相互连接的导线
 * （同一绞接点按 pin 拆出的圆点之间的串联线；不同绞接点之间的直连线同理）。
 *
 * 必须按**端点结构**识别，不能按颜色：后端给无颜色标注的普通导线下发的是黑色
 * （见 {@link COLOR_SERIAL_LINK_RENDER} 的说明），按颜色认会把它们误伤。
 * 灰色 COLOR_SERIAL_LINK 仍作为兜底（后端口径里只有串联线用它）。
 *
 * ⚠️ 只能在**所有 cell 都入图之后**调用：节点与导线交错入图，addX6Edge 执行时
 * 端点节点可能还没加进来，那时按 id 查不到 shape。
 */
function isSerialLinkEdge(edge: Edge): boolean {
  const g = graph
  if (!g) {
    return false
  }
  const shapeOf = (id: unknown) =>
    String((id && g.getCellById(String(id))?.shape) ?? '')
  const src = edge.getSourceCellId()
  const tgt = edge.getTargetCellId()
  if (!src || !tgt) {
    return false
  }
  const stroke = String(edge.attr('line/stroke') ?? '').toLowerCase()
  return (
    stroke === COLOR_SERIAL_LINK ||
    (shapeOf(src) === 'circle' && shapeOf(tgt) === 'circle')
  )
}

/**
 * 渲染收尾时统一改写绞接点相互连接导线的颜色（→ 黑色）并登记抬层。
 * 颜色/层级/线宽三类口径都以这里识别出的串联线为准。
 */
function restyleSerialLinks() {
  const g = graph
  if (!g) {
    return
  }
  for (const edge of g.getEdges()) {
    if (isSerialLinkEdge(edge)) {
      edge.attr('line/stroke', COLOR_SERIAL_LINK_RENDER)
      serialLinkQueue.push(edge)
    }
  }
}

/* ============ 线色标注避让（P0：标注层整治，2026-10-15） ============ */

/** 屏幕空间 AABB（getBoundingClientRect 口径） */
interface ScreenBox {
  left: number
  top: number
  right: number
  bottom: number
}

/** 标注沿导线挪动的候选距离：当前值优先（保证幂等），再按「近中点 → 远中点」展开 */
const WIRE_LABEL_DISTANCE_CANDIDATES = [0.35, 0.65, 0.25, 0.75, 0.15, 0.85]

function screenBoxesOverlap(a: ScreenBox, b: ScreenBox): boolean {
  return a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top
}

/**
 * 线色标注避让：标注白盒与**端口针脚号/定义**、**绞接点编号**或**其它线色标注**重叠时，
 * 沿导线把该标注挪到 candidates 里第一个不撞的距离；都撞则保留重叠最少的位置。
 *
 * <p><b>为什么在屏幕空间判定</b>：视口变换是等比缩放 + 平移，不改变重叠关系，
 * 因此所有元素（端口文字 / 绞接点编号 / 标注盒）都用 getBoundingClientRect 即可互相比对。
 *
 * <p><b>候选盒为什么解析算而不重渲染</b>：标注盒 = 「路径弧长点 ± 标签尺寸 × 缩放」。
 * X6 把标签挂在 `path.getPointAtLength(distance × total)` 上（见 EdgeView 的
 * tangentAtLength 实现），于是每个候选距离的盒子都能在读阶段一次算出，
 * 全程「先读后写」、每条边只写一次模型，没有布局抖动。
 *
 * <p>确定性：按边 id 升序处理，已处理边的盒子作为后续边的障碍；同一输入 → 同一结果，
 * 反复执行幂等（当前距离不撞就不写模型，保存/重开不会二次漂移）。
 */
/**
 * 轮询到「所有带标注边的 label rect + path 都在 DOM 中就位」再跑线色标注避让。
 *
 * <p>为什么需要它：X6 的渲染是异步 Scheduler，边标签的 DOM 比端口文字还晚若干帧才 flush
 * （实测首帧仅部分边的 labelContainer 就位）。避让要读 label rect 的尺寸和 path 的屏幕变换，
 * 读到空就会整条边被跳过、静默不避让。这里用 rAF 轮询就绪信号，避免依赖具体帧数。
 *
 * <p>最多轮询 {@link AVOID_READY_MAX_FRAMES} 帧（~160ms）兜底，防个别边始终不渲染时无限等。
 */
const AVOID_READY_MAX_FRAMES = 10
function runAvoidWhenLabelsReady(attempt = 0): void {
  const g = graph
  if (!g) {
    return
  }
  const labeled = g
    .getEdges()
    .filter(
      (e: any) => (e.getLabels?.() || []).length > 0 && (e.getData?.() || {}).isHarness !== true,
    )
  const allReady = labeled.every((e: any) => {
    const view = e.findView(g)
    const labelContainer = (view as unknown as { labelContainer?: SVGGElement | null } | null)
      ?.labelContainer
    return !!labelContainer?.querySelector('rect') && !!view?.container?.querySelector('path')
  })
  if (allReady || attempt >= AVOID_READY_MAX_FRAMES) {
    avoidWireLabelCollisions()
  } else {
    requestAnimationFrame(() => runAvoidWhenLabelsReady(attempt + 1))
  }
}

function avoidWireLabelCollisions() {
  const g = graph
  if (!g) {
    return
  }
  const scale = g.zoom() || 1

  // —— 读阶段 1：静态障碍物（端口针脚号/定义 + 绞接点编号）——
  const obstacles: ScreenBox[] = []
  for (const node of g.getNodes()) {
    const el = node.findView(g)?.container as SVGGElement | undefined
    if (!el) {
      continue
    }
    el.querySelectorAll('g.x6-port-body text').forEach((t) => {
      const r = t.getBoundingClientRect()
      // 空文本（display:none 的占位）宽高为 0，天然被过滤
      if (r.width > 0 && r.height > 0) {
        obstacles.push({ left: r.left, top: r.top, right: r.right, bottom: r.bottom })
      }
    })
    // 绞接点编号：shape 'circle'（hinge / hinge_point）节点的直接 text 子元素
    if (node.shape === 'circle') {
      const label = el.querySelector('text')
      if (label) {
        const r = label.getBoundingClientRect()
        if (r.width > 0 && r.height > 0) {
          obstacles.push({ left: r.left, top: r.top, right: r.right, bottom: r.bottom })
        }
      }
    }
  }

  // —— 读阶段 2：每条带标注边（非线束）的路径 / 标签尺寸 / 屏幕变换 ——
  interface LabelGeom {
    edge: any
    pathEl: SVGPathElement
    ctm: DOMMatrix
    total: number
    w: number
    h: number
    current: number
  }
  const geoms: LabelGeom[] = []
  const labeledEdges = g
    .getEdges()
    .filter(
      (e: any) => (e.getLabels?.() || []).length > 0 && (e.getData?.() || {}).isHarness !== true,
    )
    .sort((a: any, b: any) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0))

  for (const edge of labeledEdges) {
    const view = edge.findView(g)
    // 边组内第一个 path 是命中区、第二个是可见线，几何相同；取第一个即可。
    // labelContainer 是 EdgeView 的 protected 成员（X6 默认标签 markup 的容器），
    // 这里按本文件惯例窄转接读取，不引入 any 传染。
    const labelContainer = (view as unknown as { labelContainer?: SVGGElement | null } | null)
      ?.labelContainer
    const pathEl = view?.container?.querySelector('path') as SVGPathElement | null
    const rectEl = labelContainer?.querySelector('rect') as SVGRectElement | null
    if (!pathEl || !rectEl) {
      continue
    }
    const ctm = pathEl.getScreenCTM()
    if (!ctm) {
      continue
    }
    const total = pathEl.getTotalLength()
    const w = (Number(rectEl.getAttribute('width')) || 0) * scale
    const h = (Number(rectEl.getAttribute('height')) || 0) * scale
    if (!(total > 0) || !(w > 0 && h > 0)) {
      continue
    }
    const pos = (edge.getLabels()[0] as any)?.position
    const current = typeof pos === 'number' ? pos : (pos?.distance ?? 0.5)
    geoms.push({ edge, pathEl, ctm, total, w, h, current })
  }

  // —— 决策 + 写阶段 ——
  for (const geom of geoms) {
    const boxAt = (distance: number): ScreenBox => {
      const d = Math.max(0, Math.min(1, distance)) * geom.total
      const p = geom.pathEl.getPointAtLength(d).matrixTransform(geom.ctm)
      return {
        left: p.x - geom.w / 2,
        top: p.y - geom.h / 2,
        right: p.x + geom.w / 2,
        bottom: p.y + geom.h / 2,
      }
    }
    const tried = [
      geom.current,
      ...WIRE_LABEL_DISTANCE_CANDIDATES.filter((d) => d !== geom.current),
    ]
    let chosen = geom.current
    let chosenBox: ScreenBox | null = null
    let bestHits = Number.POSITIVE_INFINITY
    for (const d of tried) {
      const box = boxAt(d)
      const hits = obstacles.reduce((n, o) => (screenBoxesOverlap(box, o) ? n + 1 : n), 0)
      if (hits === 0) {
        chosen = d
        chosenBox = box
        break
      }
      if (hits < bestHits) {
        bestHits = hits
        chosen = d
        chosenBox = box
      }
    }
    // 本边盒子成为后续边的障碍（顺序贪心，保证确定性）
    if (chosenBox) {
      obstacles.push(chosenBox)
    }
    if (chosen !== geom.current) {
      geom.edge.prop('labels/0/position', { distance: chosen, offset: 0 })
    }
  }
}

/** 渲染 X6 格式连线（保留后端 attrs 线样式，强制无箭头） */
function addX6Edge(item: any) {
  if (!graph || !item) {
    return
  }
  const source = normalizeEndpoint(item.source ?? item.from)
  const target = normalizeEndpoint(item.target ?? item.to)
  if (!source || !target) {
    return
  }
  const line = { ...item.attrs?.line, targetMarker: null }
  if (!line.stroke) {
    // 兜底色与后端 UNKNOWN_CSS 保持一致，避免「后端给了色 / 后端没给色」两种情况下画布颜色口径不一
    line.stroke = '#333333'
  }
  // 导线标注只缩写颜色词（绿色 → 绿、绿色/棕色 → 绿/棕）；线号等其它文字不受影响。
  // 保留原有标签样式（字号/颜色/对齐），只替换文本——否则线束线号会被改成灰色的居中标签。
  const isHarnessEdge = (item.data || {}).isHarness === true
  const labels = (item.labels || []).map((lbl: any) => ({
    attrs: {
      // 白底块（线色 / 线径描述）：与线号标签同口径，见 WIRE_LABEL_BODY
      body: WIRE_LABEL_BODY,
      label: {
        fontSize: 10,
        // 线色标注压线后的可读性优先：#888888 在 3pt 导线上一放大就糊。
        // 画布取 #555555（比节点名浅一档，保留「线色 < 节点名」的字重层级）；
        // **导出另按参考样图统一成黑字**（svg-wire-style#normalizeEdgeLabels），两者口径不同是刻意的。
        fill: '#555555',
        // 白色描边光晕：文字压在导线上时，用光晕把字底的导线盖住，保证可读（标准例图同款）。
        // ⚠️ 只对同层元素有效：压得住「自己那根线」（标签渲染在本边 path 之后），
        // 压不住后渲染的其它导线穿过文字 —— 那是标准也接受的样子。
        paintOrder: 'stroke',
        stroke: '#ffffff',
        strokeWidth: 2.6,
        strokeLinejoin: 'round',
        // 线束线号向左让开端点手柄的圆点（见 HARNESS_LABEL_DX）
        ...(isHarnessEdge ? { dx: HARNESS_LABEL_DX } : {}),
        ...(lbl.attrs?.label || {}),
        text: shortenColorLabel(String(lbl.attrs?.label?.text ?? '')),
      },
    },
    // 垂直于导线的偏移：标准 1.11 要求线色/线径标注**压在导线的中间区域**
    // （文字压线 + 白色描边光晕保证可读，见上方 label 样式）。
    // 旧实现用 offset: -18 把文字浮到线旁，与标准例图不一致；
    // 存图里可能带着旧的 -18 position，这里统一归一成 0，保证所有导线的色标展示一致。
    // distance 仍尊重后端/存图给的值（缺省 0.5 = 线中点）。
    //
    // ⚠️ 线束横线的标注是**线号**（贴在横线左端），不是线色，不能套用这个默认偏移：
    // 套上以后线号会整块浮到横线上方，表现为「保存后重新进入就错位了」。
    position: isHarnessEdge
      ? (lbl.position ?? 0)
      : (() => {
          const p = lbl.position
          const distance =
            typeof p === 'number'
              ? p
              : p && typeof p === 'object'
                ? (p.distance ?? 0.5)
                : 0.5
          return { distance, offset: 0 }
        })(),
  }))

  // 绞接点相互连接的导线不在这里识别：节点与导线交错入图，此刻端点节点的 shape
  // 还查不到，统一放到全部入图后的 restyleSerialLinks()（改黑色 + 登记抬层）。

  // 后端确定性布局（layoutVersion>=2）下发的正交折点：有则**原样采用** —— 用 normal 路由
  // 直连折点，避免内置 orth 路由二次重算把它们改掉（那等于把后端的正交通道白算了）。
  // 无折点（旧数据 / AI 出图 / 用户手工连线）时保持原有 orth 路由，行为完全不变。
  const backendVertices =
    Array.isArray(item.vertices) && item.vertices.length ? item.vertices : null

  const edge = graph.addEdge({
    id: item.id || `edge-${Math.random().toString(36).slice(2)}`,
    source,
    target,
    ...(backendVertices ? { vertices: backendVertices } : {}),
    // 存图显式指定了非默认路由器就照用；默认/缺省时才按两端形状选：
    // 接了模块框 mini 插头的导线走 manhattan（避障，不穿框内），其余维持 orth（三条既有规则）
    router: backendVertices
      ? { name: 'normal' }
      : item.router?.name && item.router.name !== 'orth'
        ? item.router
        : routerForEdge(graph, source, target),
    // 拐角一律直角：忽略存图/后端 JSON 里的 connector（历史数据可能是 rounded）
    connector: { name: 'normal' },
    attrs: { line },
    labels,
    data: item.data || {},
  })
  // 端点手柄：拖动导线端点可改接，或拖到另一条导线上形成 T 形分支
  // 交接处（绞接点 / 另一条导线）那一端不挂手柄
  syncEdgeEndTools(edge)
  const isHarness = (item.data || {}).isHarness === true
  // 线束线支持双击线号就地编辑
  if (isHarness) attachHarnessEditor(edge)
  // 记录标注原文（放在 WeakMap 而非 cell data，避免污染保存出去的 JSON），
  // 保存前可用 restoreRawEdgeLabels 还原，防止缩写被持久化。
  // 线束线号是用户可编辑的业务文本（非后端颜色标注），不记原文——否则保存时
  // restoreRawEdgeLabels 会把用户改过的线号又还原成旧值。
  if (labels.length && !isHarness) {
    rawLabelTexts.set(
      edge,
      (item.labels || []).map((lbl: any) => String(lbl.attrs?.label?.text ?? '')),
    )
  }
}

/**
 * 自动布局（按钮入口）：复用打开图时的 Dagre 层次布局（真实尺寸、TB 分层，
 * 与 layoutX6Nodes 同一套参数），替换原先不考虑节点尺寸、与电路图分层语义
 * 相悖的力导向算法 —— 力导向把图排成「毛线团」，层次布局才能保证电源在上、
 * 负载在下、同层对齐的电路图阅读习惯。
 *
 * 保险丝盒（fuse_box）是框架节点：盒与其内部摆设视为整体不动，不参与重排，
 * 否则盒里的保险丝 / 继电器会被 Dagre 拽出盒外（与渲染期排除 fuse_box 同一口径）。
 *
 * 排完后做电源/接地分带（bandPowerGround）：电源永远在最上方一条带、
 * 搭铁永远在最下方一条带，与后端确定性布局的排版惯例一致。
 */
function autoLayout() {
  if (!graph) return
  const allNodes = graph.getNodes()
  if (allNodes.length <= 1) return

  const boxes = allNodes.filter((n) => n.shape === 'fuse_box')
  const insideFramework = (n: Node) =>
    boxes.some((box) => {
      if (box.id === n.id) return true
      const bp = box.getPosition()
      const bs = box.getSize()
      const p = n.getPosition()
      const s = n.getSize()
      return (
        p.x >= bp.x && p.y >= bp.y && p.x + s.width <= bp.x + bs.width && p.y + s.height <= bp.y + bs.height
      )
    })
  const nodes = allNodes.filter((n) => !insideFramework(n))

  const dagre = new DagreLayout({
    type: 'dagre',
    rankdir: 'TB',
    nodesep: 60,
    ranksep: 120,
    begin: [40, 40],
  })
  // 用画布上的真实尺寸（已含用户手动调整与后端 size），比渲染期从 JSON 估算更准
  dagre.nodes = nodes.map((n) => {
    const size = n.getSize()
    return { id: n.id, x: 0, y: 0, size: [size.width, size.height] as [number, number] }
  })
  // Dagre 要求每条边的两端都在 nodes 里：T 形分支（端点是另一条导线）等
  // 非节点端点喂进去会让 dagre 读 undefined.x 抛错，只保留两端都是参与节点的边
  const layoutNodeIds = new Set(nodes.map((n) => n.id))
  dagre.edges = graph
    .getEdges()
    .map((e) => ({ source: e.getSourceCellId(), target: e.getTargetCellId() }))
    .filter((e) => e.source && e.target && layoutNodeIds.has(e.source) && layoutNodeIds.has(e.target))

  let result: any
  try {
    result = dagre.execute()
  } catch {
    // 布局失败保持原样：点按钮不应破坏当前图
    return
  }

  // dagre 返回节点中心坐标，换算成左上角，并记录电源/接地标记供分带
  const entries: LayoutBandEntry[] = []
  const nodeById = new Map<string, Node>()
  for (const n of result?.nodes || []) {
    const node = graph.getCellById(String(n.id))
    if (!node || !node.isNode()) continue
    const size = node.getSize()
    const data = node.getData() as any
    const id = String(n.id)
    nodeById.set(id, node)
    entries.push({
      id,
      x: n.x - size.width / 2,
      y: n.y - size.height / 2,
      width: size.width,
      height: size.height,
      power: isPowerForLayout(node.shape, String(data?.type ?? '')),
      ground: isGroundForLayout(node.shape, String(data?.type ?? '')),
    })
  }
  if (!entries.length) return
  // 电源提到最上带、接地压到最下带（排版惯例：电源永远在最上方、搭铁永远在最下方）
  bandPowerGround(entries)

  // dagre 以 begin=[40,40] 为原点输出；把结果平移到参与节点当前所在区域，
  // 避免重排后整体瞬移到画布原点、与不动的框架节点拉开大距离
  let dagreMinX = Infinity
  let dagreMinY = Infinity
  for (const e of entries) {
    dagreMinX = Math.min(dagreMinX, e.x)
    dagreMinY = Math.min(dagreMinY, e.y)
  }
  let curMinX = Infinity
  let curMinY = Infinity
  for (const n of nodes) {
    const p = n.getPosition()
    curMinX = Math.min(curMinX, p.x)
    curMinY = Math.min(curMinY, p.y)
  }
  if (!Number.isFinite(dagreMinX) || !Number.isFinite(curMinX)) return
  const offsetX = curMinX - dagreMinX
  const offsetY = curMinY - dagreMinY
  for (const e of entries) {
    nodeById.get(e.id)?.setPosition(e.x + offsetX, e.y + offsetY)
  }

  // 节点挪位后，后端按旧坐标预算的正交折点全部过时：解除钉住（清折点 + normal→orth），
  // 导线由 orth 路由按新位置重新走线 —— 与 node:moved 手拖节点的处理一致
  graph.getEdges().forEach((edge) => releasePinnedVertices(edge))

  // 布局完成后自适应缩放。下限放宽到 0.05：TB 层次布局通常比原排版更高，
  // 若钳在全局最小缩放 0.2，深图会超出视口（底部被裁），用户点完按钮看不到全貌；
  // 只是「这一次适配」的下限，手动缩放的下限（MIN_SCALE）不受影响。
  fitContent(80, 1.0, 0.05)
}

/**
 * 画布真正可用的「布局盒子」。
 *
 * X6 会把传入的容器元素本身写成固定 px 的内联宽高（transform.resize），
 * 所以容器尺寸只反映上一次同步结果、并不跟随父级布局变化；
 * 而 `.circuit-viewer`（其父级）是随外部布局伸缩的盒子，量它才能拿到真实可用尺寸。
 */
function getLayoutBox(): HTMLElement | null {
  const el = containerRef.value
  if (!el) return null
  return el.parentElement ?? el
}

/**
 * 同步画布尺寸到容器的实际尺寸。
 * X6 autoResize 关闭时画布不会随容器变化，需显式 resize，否则容器多出来的区域
 * 不在画布覆盖范围内，会出现无法缩放/平移的死区。
 *
 * ⚠️ 这里必须量 `getLayoutBox()`（容器父级）而不是 X6 容器本身：
 * X6 在 `transform.resize()` 中会把容器写成固定 px 的内联宽高
 * （node_modules/@antv/x6/es/graph/transform.js），容器自身尺寸从此被「钉死」，
 * 父级布局变化（浏览器全屏、窗口缩放、右侧面板宽度切换）都不会改变它，
 * ResizeObserver 也不会回调 —— 表现就是「全屏后画布仍是旧尺寸、图只占一块区域」。
 */
function syncGraphSize() {
  if (!graph) return
  const box = getLayoutBox()
  if (!box) return
  const width = box.clientWidth
  const height = box.clientHeight
  if (width <= 0 || height <= 0) return
  if (width === syncedSize.width && height === syncedSize.height) return
  syncedSize = { width, height }
  graph.resize(width, height)
  // 首屏容器尺寸可能晚于画布创建，若用户尚未手动缩放则重新适配一次内容
  if (!userZoomed) {
    fitContent()
  }
}

/** 内容等比适配画布并居中；标记为程序化缩放，避免被误判为用户手动缩放 */
function fitContent(padding = 20, maxScale = 1.2, minScale = MIN_SCALE) {
  if (!graph) return
  programmaticScale = true
  try {
    graph.zoomToFit({ padding, maxScale, minScale })
  } finally {
    programmaticScale = false
  }
  emit('scale-change', graph.zoom())
}

/** 放大（相对当前比例，上限 MAX_SCALE） */
function zoomIn() {
  if (!graph) return
  userZoomed = true
  graph.zoom(ZOOM_STEP, { minScale: MIN_SCALE, maxScale: MAX_SCALE })
}

/** 缩小（相对当前比例，下限 MIN_SCALE） */
function zoomOut() {
  if (!graph) return
  userZoomed = true
  graph.zoom(-ZOOM_STEP, { minScale: MIN_SCALE, maxScale: MAX_SCALE })
}

/** 适应画布：等比缩放并居中全部内容 */
function fitView() {
  userZoomed = false
  fitContent()
}

/**
 * 缩放到 100%（聚焦入口）：以当前视口中心为基准放大到实际像素，
 * 用于「 fit 之后想看清局部」的场景——比连续点放大快，且不改变视口中心。
 */
function zoomToActual() {
  if (!graph) return
  userZoomed = true
  graph.zoomTo(1, { minScale: MIN_SCALE, maxScale: MAX_SCALE })
}

/** 获取 Graph 实例，供外部直接操作画布 */
function getGraph(): Graph | null {
  return graph
}

/** 按记录的原文重写连线标注文本（shorten=false 时应用缩写） */
function relabelEdges(shorten: boolean) {
  if (!graph) return
  for (const edge of graph.getEdges()) {
    const raw = rawLabelTexts.get(edge)
    if (!raw?.length) continue
    edge.setLabels(
      edge.getLabels().map((lbl: any, i: number) => {
        const text = raw[i] ?? String(lbl?.attrs?.label?.text ?? '')
        return {
          ...lbl,
          attrs: {
            ...lbl.attrs,
            label: { ...lbl.attrs?.label, text: shorten ? shortenColorLabel(text) : text },
          },
        }
      }),
    )
  }
}

/** 把连线上的颜色标注还原为原始文本（保存前调用，避免缩写被持久化） */
function restoreRawEdgeLabels() {
  relabelEdges(false)
}

/**
 * 序列化画布内容：先把被缩写的颜色标注还原成原文再 toJSON，
 * 完成后重新压缩回缩写，保证「存的是原文、显示的是缩写」。
 *
 * 顶层 `layout` 标记不随 cells 序列化，需要显式带回去；否则下次打开这份数据时
 * 前端会认为坐标不可信、重跑一遍自动布局，把后端算好的排版覆盖掉。
 * 同理，`manualSizes`（用户手拖过的节点尺寸记录）也不随 cells 序列化，
 * 需要显式带回去，让后端在「重新生成」时把那些节点当"初始值"保留、不被重算覆盖。
 */
function getSerializableJSON(): string {
  if (!graph) return ''
  // 标签「原文 ↔ 缩写」往返只是序列化细节，**不能进撤销栈**：
  // restore/relabel 都是真实的 setLabels，不屏蔽的话每保存一次，
  // Ctrl+Z 头两步都变成在翻标签文字（缩写 → 原文 → 缩写），用户看着像"撤销没反应"。
  graph.disableHistory()
  try {
    restoreRawEdgeLabels()
    const payload: Record<string, any> = graph.toJSON()
    if (backendLayout) {
      payload.layout = backendLayout
    } else {
      // 手工编辑的图没有后端坐标系标记 —— 显式声明「这批坐标已经定稿」，否则下次打开
      // 会被 Dagre 从头重排（用户摆的位置全丢，自由点导线还会因此脱开，见 renderCells 注释）。
      // 后端只把整个 JSON 当字符串存，多一个字段不影响。
      payload.manualLayout = true
    }
    // 坐标契约版本原样带回（后端契约要求；丢了就无法判断坐标按哪一版契约产出）
    if (backendLayoutVersion != null) {
      payload.layoutVersion = backendLayoutVersion
    }
    if (Object.keys(manualSizes).length > 0) {
      payload.manualSizes = manualSizes
    }
    const json = JSON.stringify(payload)
    relabelEdges(true)
    return json
  } finally {
    graph.enableHistory()
  }
}

/** 获取当前选中的 cell（节点或连线） */
function getSelectedCells() {
  if (!graph) return []
  return graph.getSelectedCells()
}

/** 获取选中单元格的详细信息（类型 + 数据） */
function getSelectedCellInfo(): { type: 'node' | 'edge' | null; data: Record<string, any> | null } {
  if (!graph) return { type: null, data: null }
  const cells = graph.getSelectedCells()
  if (cells.length === 0) return { type: null, data: null }
  const cell = cells[0]!
  if (cell.isNode()) {
    return {
      type: 'node',
      data: {
        shape: cell.shape,
        position: cell.getPosition(),
        size: cell.getSize(),
        ...(cell.getData() || {}),
        id: cell.id,
      },
    }
  }
  if (cell.isEdge()) {
    return {
      type: 'edge',
      data: {
        source: cell.getSource(),
        target: cell.getTarget(),
        labels: cell.getLabels(),
        ...(cell.getData() || {}),
        id: cell.id,
      },
    }
  }
  return { type: null, data: null }
}

/** 删除指定 cell；双色线是「主边 + 副边」一个整体，删到任意一边就两条一起删 */
function removeCellById(cellId: string) {
  if (!graph) return
  const cell = graph.getCellById(cellId)
  if (!cell) return
  const counterpart = dualCounterpartOf(cell)
  graph.removeCell(cell)
  if (counterpart) graph.removeCell(counterpart)
}

/**
 * 在 circuit-component 与 circuit-component-incomplete 之间互相转换。
 *
 * 只改节点自身的 `shape` 属性，不删节点、不动连线。
 *
 * 为什么改完 shape 还要手动重挂组件：
 * x6-vue-shape 的 VueShapeView 只把 `component` 属性变化映射为重渲染动作
 * （见 node_modules/@antv/x6-vue-shape/es/view.js），改 `shape` 本身不会触发
 * 组件重挂载 —— 画布上仍是旧符号。这里直接调视图的 renderVueComponent()，
 * 与它自己收到 vue action 时的行为完全一致（卸载旧组件 → 按新 shape 挂新组件）。
 *
 * ⚠️ 不要用「同 id 先删后建」来换 shape：X6 渲染器是异步的，旧视图还没卸载时
 * 同 id 新节点就会建出新视图，视图表里的旧视图变成孤儿 —— 新旧两套组件叠在
 * 同一个节点上渲染（实测：直边矩形底下叠着 S 型断裂边）。
 */
function convertComponentShape(cellId: string) {
  if (!graph) return
  // 核心转换（改 shape + 重挂 Vue 视图）抽到独立 helper，便于复用与复现验证
  const ok = convertComponentShapeCore(graph, cellId)
  if (!ok) return

  const node = graph.getCellById(cellId) as any
  // 选中新节点并刷新右侧属性面板
  graph.resetSelection(node)
  emit('cell-click', {
    type: 'node',
    data: {
      shape: node.shape,
      position: node.getPosition(),
      size: node.getSize(),
      ...(node.getData() || {}),
      id: node.id,
      ports: node.getPorts().map((p: any) => ({ id: p.id, group: p.group })),
    },
  })
}

/**
 * 元件插头「调整朝向」：按 {@link ELEMENT_PLUG_ORIENTATION_CYCLE} 顺时针切到下一朝向
 * （down → left → up → right → down）。右键菜单「调整朝向」逐次调用本方法。
 *
 * 一次操作做四件事，保证「图形、尺寸、端口、连线」四处同源：
 * 1. **图形**：写 `data.orientation` —— 组件（`ElementPlugNode.vue`，`effect:['data']`）
 *    按共享的 `elementPlugFrame` 自动重绘（viewBox + 内容旋转，导出侧同源）；
 * 2. **尺寸**：竖 ↔ 横切换时宽高互换（12×21 ↔ 21×12），**中心不变**（原地旋转）。
 *    `node.resize()` API 不会触发 `node:resized`，因此不会被误记进 manualSizes；
 * 3. **端口**：重建为该朝向的两个端口——接入端（圆头端，导线终止处）+ 自由端（平端），
 *    id 用 `${nodeId}-${group}`（与 addX6Node 默认端口同命名）。groups 一并补全为 PORT_GROUPS
 *    全量四组（调色板放置的节点只带 top/bottom，转到横放前必须补出 left/right）；
 * 4. **连线**：把连在该节点上的边按「端语义」迁移——旧接入端 → 新接入端、旧自由端 →
 *    新自由端；历史 4 端口数据里挂在其它组（与当前朝向无关的侧边桩）上的边并入**接入端**
 *    （接线语义）；端点没有 port 引用的边一并补成接入端，避免 resize 后锚点漂移。
 */
function rotateElementPlug(cellId: string) {
  if (!graph) return
  const cell = graph.getCellById(cellId) as any
  if (!cell || cell.isNode?.() !== true || cell.shape !== 'circuit-element-plug') return

  const data = (cell.getData() || {}) as Record<string, any>
  const from = elementPlugOrientationOf(data)
  const to = ELEMENT_PLUG_ORIENTATION_CYCLE[
    (ELEMENT_PLUG_ORIENTATION_CYCLE.indexOf(from) + 1) % ELEMENT_PLUG_ORIENTATION_CYCLE.length
  ]!

  // ---- 1) 尺寸：竖 ↔ 横互换，中心不变（原地旋转）。
  // 位置保持精确浮点（不 round）：保证任意次循环旋转后坐标不累积漂移。
  if (elementPlugFrame(from).horizontal !== elementPlugFrame(to).horizontal) {
    const size = cell.getSize()
    const pos = cell.getPosition()
    const w = size.height
    const h = size.width
    cell.resize(w, h)
    cell.setPosition(pos.x + size.width / 2 - w / 2, pos.y + size.height / 2 - h / 2)
  }

  // ---- 2) 连线迁移（必须在端口重建**之前**：需要从旧端口解析 group）
  const leadFrom = ELEMENT_PLUG_LEAD_GROUP[from]
  const baseFrom = ELEMENT_PLUG_BASE_GROUP[from]
  const leadTo = ELEMENT_PLUG_LEAD_GROUP[to]
  const baseTo = ELEMENT_PLUG_BASE_GROUP[to]
  const groupMap = new Map<string, string>([
    [leadFrom, leadTo],
    [baseFrom, baseTo],
  ])
  const oldPorts: any[] = cell.getPorts()
  const nextPortId = (group: string) => `${cell.id}-${group}`
  for (const edge of graph.getEdges()) {
    for (const type of ['source', 'target'] as const) {
      const term = (edge as any)[type]
      if (!term || term.cell !== cell.id) continue
      const oldGroup = String(oldPorts.find((p) => p.id === term.port)?.group || '')
      const nextGroup = groupMap.get(oldGroup) ?? leadTo
      ;(edge as any).prop(type, { ...term, port: nextPortId(nextGroup) })
    }
  }

  // ---- 3) 端口重建：仅保留引线端 + 圆头端两个；groups 补全为全量四组（防调色板节点缺 left/right）
  cell.setProp('ports', {
    groups: JSON.parse(JSON.stringify(PORT_GROUPS)),
    items: [
      { id: nextPortId(leadTo), group: leadTo },
      { id: nextPortId(baseTo), group: baseTo },
    ],
  })

  // ---- 4) 图形朝向（组件按 data.orientation 重绘）→ 选中 + 刷新属性面板（与 convertComponentShape 同款收尾）
  cell.setData({ ...data, orientation: to }, { overwrite: true })
  graph.resetSelection(cell)
  const existingData = (cell.getData() || {}) as Record<string, any>
  emit('cell-click', {
    type: 'node',
    data: {
      shape: cell.shape,
      position: cell.getPosition(),
      size: cell.getSize(),
      ...existingData,
      id: cell.id,
      ports: cell.getPorts().map((p: any) => ({ id: p.id, group: p.group })),
    },
  })
}

/**
 * 修改导线的线径标注（自由文本）。
 *
 * - **只改画布 + diagram_json**（`data.wireGauge`），不回写 `circuit_wires`；
 * - 双色线的标注在主边上，选中副边时也落到主边；
 * - 颜色段原样保留、只替换线径段（`红 0.5` → `红 <gauge>`；`黄/黑 0.75` → `黄/黑 <gauge>`）；
 *   传空串表示去掉线径段，只留颜色名；
 * - 标签样式（白底块/字号/位置）沿用现有标签，原本没有标签时按 addX6Edge 同口径补一条；
 * - 线束横线的文字是线号不是线色/线径，不参与（返回 false）。
 */
function setEdgeWireGauge(edgeId: string, gauge: string): boolean {
  if (!graph || !edgeId) return false
  const info = getWireColorInfo(edgeId)
  if (!info || info.isHarness) return false
  const main = graph.getCellById(info.mainEdgeId) as any
  if (!main || main.isEdge?.() !== true) return false

  const text = String(gauge ?? '').trim()
  const raw = rawLabelTexts.get(main)
  const current = raw?.[0] ?? String(main.getLabels?.()[0]?.attrs?.label?.text ?? '')
  const parsed = parseWireLabel(current)
  // 兜底用面板已解析出的线色名：标注缺失（手绘线）时也能拼出「颜色 + 线径」
  const outerName = parsed.outerName || info.outerName || ''
  const innerName = parsed.innerName || info.innerName || ''
  const next = buildWireLabel(outerName, innerName, text)

  const data = { ...(main.getData() || {}) }
  if (text) data.wireGauge = text
  else delete data.wireGauge
  main.setData(data, { overwrite: true })

  const labels = main.getLabels() || []
  if (labels.length) {
    main.setLabels([
      {
        ...labels[0],
        attrs: {
          ...labels[0].attrs,
          label: { ...labels[0].attrs?.label, text: shortenColorLabel(next) },
        },
      },
      ...labels.slice(1),
    ])
    if (raw?.length) raw[0] = next
    else rawLabelTexts.set(main, [next])
  } else if (next) {
    // 与 addX6Edge 同口径：白底块 + 压线文字 + 线中点
    main.setLabels([
      {
        attrs: {
          body: WIRE_LABEL_BODY,
          label: {
            text: shortenColorLabel(next),
            fontSize: 10,
            fill: '#555555',
            paintOrder: 'stroke',
            stroke: '#ffffff',
            strokeWidth: 2.6,
            strokeLinejoin: 'round',
          },
        },
        position: { distance: 0.5, offset: 0 },
      },
    ])
    rawLabelTexts.set(main, [next])
  }
  return true
}

/**
 * 在画布本地坐标处新增一个「线束」图元（一束并排导线 + 左端线号）。
 * 属于前端新增元素（非后端数据），用于编辑器里就地添加。
 */
function addHarness(localPos: { x: number; y: number }, labels?: string[]): string[] {
  if (!graph) return []
  const list = labels && labels.length ? labels.map((s) => String(s ?? '')) : [...HARNESS_DEFAULT_LABELS]
  const width = HARNESS_WIDTH
  const height = harnessHeight(list.length)
  const left = localPos.x - width / 2
  const top = localPos.y - height / 2
  const groupId = `harness-${Date.now()}`
  const ids: string[] = []

  list.forEach((no, i) => {
    const y = top + HARNESS_ROW_H * (i + 0.5)
    const id = `${groupId}-${i + 1}`
    const created = graph!.addEdge({
      id,
      // 两端是「自由点」：线束横线不挂在任何节点上
      source: { x: left, y },
      target: { x: left + width, y },
      // 必须是直线（orth 会把横线折成直角）
      router: { name: 'normal' },
      connector: { name: 'normal' },
      attrs: { line: { stroke: '#111827', strokeWidth: 1.4, targetMarker: null } },
      // 线号标在线的左端（textAnchor: end → 文字落在线的左侧）
      labels: [
        {
          attrs: {
            // dx：向左让开端点手柄的圆点，避免最后一个字被圆点盖住（见 HARNESS_LABEL_DX）
            body: WIRE_LABEL_BODY,
            label: { text: no, fontSize: 11, fill: '#111827', textAnchor: 'end', dx: HARNESS_LABEL_DX },
          },
          position: 0.0,
        },
      ],
      data: { harnessId: groupId, isHarness: true, index: i, wireNumber: no, label: no, name: no },
    })
    // 支持双击线号就地编辑
    attachHarnessEditor(created)
    // 每根线挂端点手柄：拖动端点即可单独调整该根线的位置（拖动线身仍按整束移动）
    syncEdgeEndTools(created)
    ids.push(id)
  })
  return ids
}

/**
 * 连接桩改名的历史命令数据（自定义 History 命令，见 `new History({ eventNames })`）。
 *
 * 为什么不用「普通模型事件 + model batch」：
 * X6 的 store 把所有 setByPath 归并到**顶层属性**（端口的插入/删除都发
 * `cell:change:ports`），一个 batch 里两次端口变更会被 History 合并成一条命令，
 * 且合并时被排到边命令之后 —— 撤销时先还原端口数组，导线还指着新桩，
 * 被 `Node#processRemovedPort` 当成悬边删掉（实测：改名后一次 Ctrl+Z 导线消失）。
 * 自定义命令由 {@link applyRenamePort} 全权负责施加/回滚，顺序固定为
 * 「先改导线端点（纯数据态，不触发 processRemovedPort）、再改端口数组」，
 * 撤销与重走两个方向都不会误删导线。
 */
interface RenamePortEnd {
  edgeId: string
  end: 'source' | 'target'
}
interface RenamePortCommand {
  cellId: string
  oldPortId: string
  newPortId: string
  /** 改名前后的完整端口数组（深拷贝，撤销/重走时反复使用） */
  oldItems: any[]
  newItems: any[]
  /** 端点落在旧桩上的导线 */
  ends: RenamePortEnd[]
}
const RENAME_PORT_EVENT = 'vc:rename-port'

/** 施加 / 回滚连接桩改名：先动导线端点，再改端口数组（见 RenamePortCommand 注释） */
function applyRenamePort(d: RenamePortCommand, revert: boolean) {
  if (!graph) return
  const cell = graph.getCellById(d.cellId)
  if (!cell) return
  const portId = revert ? d.oldPortId : d.newPortId
  for (const { edgeId, end } of d.ends) {
    const edge = graph.getCellById(edgeId)
    if (!edge?.isEdge()) continue
    // 展开原端点对象再替换 port/cell：保留 source/target 上可能存在的其他字段
    const terminal = (end === 'source' ? edge.getSource() : edge.getTarget()) as Record<string, any>
    const next = { ...terminal, cell: d.cellId, port: portId } as TerminalData
    if (end === 'source') {
      edge.setSource(next)
    } else {
      edge.setTarget(next)
    }
  }
  cell.setPropByPath('ports/items', revert ? d.oldItems : d.newItems)
}

/**
 * 重命名连接桩（属性面板调用，替代原先的「插新桩 → 重指导线 → 删旧桩」三步）。
 *
 * 把整件事登记为**一条**自定义 History 命令：一次 Ctrl+Z 完整还原，
 * 且撤销/重走都不会误删导线（见 {@link RenamePortCommand}）。
 * 返回 false 表示节点或旧桩不存在（调用方应中止并提示）。
 */
function renamePort(cellId: string, oldPortId: string, newPortId: string, newPortDef: any): boolean {
  if (!graph) return false
  const cell = graph.getCellById(cellId)
  if (!cell?.isNode() || !newPortDef?.id) return false
  const items = cell.getPorts() as any[]
  const index = items.findIndex((p) => String(p?.id) === oldPortId)
  if (index < 0) return false

  // 深拷贝旧数组；新数组 = 原位替换（新桩定义由调用方构造，已是新对象）
  const oldItems = items.map((p) => JSON.parse(JSON.stringify(p)))
  const newItems = [...items.slice(0, index), newPortDef, ...items.slice(index + 1)]
  const ends: RenamePortEnd[] = []
  for (const edge of graph.getConnectedEdges(cell)) {
    const source = edge.getSource() as Record<string, any>
    const target = edge.getTarget() as Record<string, any>
    if (source?.cell === cellId && source.port === oldPortId) ends.push({ edgeId: edge.id, end: 'source' })
    if (target?.cell === cellId && target.port === oldPortId) ends.push({ edgeId: edge.id, end: 'target' })
  }
  const data: RenamePortCommand = { cellId, oldPortId, newPortId, oldItems, newItems, ends }

  // 模型操作本身不入栈（期间禁用 History），只登记下面这一条自定义命令
  graph.disableHistory()
  try {
    applyRenamePort(data, false)
  } finally {
    graph.enableHistory()
  }
  // 手工入栈（默认事件不走 eventNames，原因见 new History 注释）；
  // data.id 一并带上，避免 executeCommand 里 model.getCell(undefined)
  const history = graph.getPlugin('history') as any
  history?.push({ batch: false, event: RENAME_PORT_EVENT, options: {}, data: { ...data, id: cellId } })
  return true
}

/**
 * 更新线束线号（按 harnessId 分组批量改）：同步标签文本与 data.wireNumber。
 * 线号列表长度变化时按「行高 × 根数」重排整组横线的纵向位置。
 */
function updateHarness(groupId: string, wireNumbers: string[]) {
  if (!graph) return
  const list = wireNumbers && wireNumbers.length ? wireNumbers.map((s) => String(s ?? '')) : ['']
  const group = graph
    .getEdges()
    .filter((e) => (e.getData() as any)?.harnessId === groupId)
    .sort((a, b) => Number((a.getData() as any)?.index ?? 0) - Number((b.getData() as any)?.index ?? 0))
  if (!group.length) return

  const first = group[0]!.getSource() as any
  const left = first?.x ?? 0
  const top = (first?.y ?? 0) - HARNESS_ROW_H / 2

  group.forEach((edge, i) => {
    const no = list[i] ?? ''
    const y = top + HARNESS_ROW_H * (i + 0.5)
    edge.prop('source', { x: left, y })
    edge.prop('target', { x: left + HARNESS_WIDTH, y })
    edge.setLabels([
      {
        attrs: {
          // dx：同 addHarness，线号向左让开端点手柄圆点
          body: WIRE_LABEL_BODY,
          label: { text: no, fontSize: 11, fill: '#111827', textAnchor: 'end', dx: HARNESS_LABEL_DX },
        },
        position: 0,
      },
    ])
    edge.setData({ ...(edge.getData() || {}), wireNumber: no, label: no, name: no }, { overwrite: true })
  })
}

// 配置页改线宽 → 当前画布实时按新口径重算（外径与内径都要小于对方才认得出双色，面板已限制输入）
watch(
  () => {
    const { outer, inner } = resolveWireWidths()
    return `${outer}/${inner}`
  },
  () => applyStandardWireWidths(),
)

defineExpose({
  autoLayout,
  getGraph,
  /** 撤销（Ctrl+Z）：返回 false 表示栈里没有可撤销的内容，供调用方提示 */
  undo(): boolean {
    if (!graph || !graph.canUndo()) return false
    graph.undo()
    return true
  },
  /** 重做（Ctrl+Y / Ctrl+Shift+Z）：返回 false 表示没有可重做的内容 */
  redo(): boolean {
    if (!graph || !graph.canRedo()) return false
    graph.redo()
    return true
  },
  /** 全选（Ctrl+A）：节点 + 导线一起选中（双色线副边被 Selection 插件的 filter 挡掉） */
  selectAll() {
    if (graph) graph.select(graph.getCells())
  },
  /** 重命名连接桩：登记为一条历史命令，一次 Ctrl+Z 完整还原且不误删导线 */
  renamePort,
  /** 新增线束：在指定本地坐标处生成 N 条真实导线（每根线 = 一条导线，可在线上任意位置接线） */
  addHarness,
  /** 更新某组线束的线号列表 */
  updateHarness,
  /** 选中导线的线色信息（外层/内层/标注原文），供属性面板回显 */
  getWireColorInfo,
  /** 调整导线颜色：外层/内层（双色线副边）一起改，标注与保存数据同步 */
  updateWireColors,
  /** 修改导线线径标注（自由文本）：只改画布 + data.wireGauge，不回写 circuit_wires */
  setEdgeWireGauge,
  /** 序列化画布内容（连线颜色标注会还原成原文再输出） */
  getSerializableJSON,
  getSelectedCells,
  getSelectedCellInfo,
  removeCellById,
  /** circuit-component ↔ circuit-component-incomplete 右键互转 */
  convertComponentShape,
  /** 元件插头「调整朝向」：顺时针切到下一朝向（图形 + 尺寸 + 端口 + 连线四处同源迁移） */
  rotateElementPlug,
  zoomIn,
  zoomOut,
  fitView,
  /** 缩放到 100%（聚焦入口，P0 抗缩放阅读） */
  zoomToActual,
  /** 外部强制同步画布尺寸到容器（用于右侧调色板 ↔ 属性面板切换时兜底） */
  syncSize: syncGraphSize,
  /** 父组件判断这次右键是否为「拖动平移」（是则不弹右键菜单） */
  consumeRightPan,
})
</script>

<style scoped>
.circuit-viewer {
  position: relative;
  width: 100%;
  height: 100%;
}

/* 「拖动期间禁选」只在这一个条件类下生效：从节点/导线（含其标签）按下开始拖动时由 JS 加在画布容器上
   （user-select 可继承，子树一并生效）。目的只是避免拖动过程中鼠标划过 SVG 标签被浏览器拉起文本选择
   （Edge 的「松开鼠标以搜索文本」浮层即由此而来）。平时不限制：空白处、纯文字上按下都能正常选中复制，
   不再按浏览器区别对待。 */
.circuit-viewer__canvas.is-dragging {
  user-select: none;
  -webkit-user-select: none;
}

.circuit-viewer__canvas {
  /* 缩放手柄（Transform 插件）以绝对定位挂在本容器上，需要定位上下文 */
  position: relative;
  width: 100%;
  height: 100%;
  /* 画布自己接管拖拽/平移/框选：不要交回浏览器做触屏 & 触控板手势
     （否则右键拖动时可能被识别成系统手势、或出现「滑动前进后退」） */
  touch-action: none;
  overscroll-behavior: none;
}

/* 低缩放分级降噪（P0 抗缩放阅读，见 DECLUTTER_* 阈值）：
   小字缩到屏幕上不可读时先隐掉，放大自动恢复。
   X6 渲染的 cell DOM 不在 scoped 作用域内，必须 :deep() 才能命中。 */
.circuit-viewer__canvas.is-zoom-low :deep(.x6-port-body text) {
  display: none;
}

.circuit-viewer__canvas.is-zoom-tiny :deep(g[data-shape="circle"] > text) {
  display: none;
}

/* 线束整束缩放框（自绘：X6 只为节点出缩放手柄，线束是一组独立导线） */
.vc-harness-frame {
  position: absolute;
  z-index: 5;
  border: 1px dashed #3b82f6;
  /* 框本身不吃指针事件：线束横线照旧可以点选、拖动接线，只有手柄能抓 */
  pointer-events: none;
}

.vc-harness-frame__handle {
  position: absolute;
  width: 8px;
  height: 8px;
  box-sizing: border-box;
  border: 1px solid #3b82f6;
  border-radius: 2px;
  background: #ffffff;
  pointer-events: auto;
  /* 触屏：不显式声明的话横向拖动会被浏览器当成平移抢走（同调色板项的坑） */
  touch-action: none;
}

.vc-harness-frame__handle:hover {
  background: #3b82f6;
}

/* 拖拽期「导线是否直线」辅助浮层：坐标是画布容器内 px（与 X6 手柄同一坐标系），
   纯提示 —— 不吃指针事件，拖动/点选照旧落到画布上；也不参与导出。 */
.vc-straight-guide {
  position: absolute;
  inset: 0;
  z-index: 4;
  width: 100%;
  height: 100%;
  overflow: visible;
  pointer-events: none;
}

/* 未对齐：拖动端锚点 → 理想对齐位置的「间隙」 */
.vc-sg__gap {
  stroke: #d97706;
  stroke-width: 1.5;
  stroke-dasharray: 3 2;
}

/* 未对齐：对齐之后这条导线会走的「理想走线」 */
.vc-sg__ideal {
  stroke: #94a3b8;
  stroke-width: 1.2;
  stroke-dasharray: 4 3;
  opacity: 0.85;
}

.vc-harness-frame__handle.is-top-left {
  left: -4px;
  top: -4px;
  cursor: nwse-resize;
}

.vc-harness-frame__handle.is-top-right {
  right: -4px;
  top: -4px;
  cursor: nesw-resize;
}

.vc-harness-frame__handle.is-bottom-left {
  left: -4px;
  bottom: -4px;
  cursor: nesw-resize;
}

.vc-harness-frame__handle.is-bottom-right {
  right: -4px;
  bottom: -4px;
  cursor: nwse-resize;
}

/* 左右手柄做成竖向短条，直观表达「只加长、不改行距」 */
.vc-harness-frame__handle.is-left,
.vc-harness-frame__handle.is-right {
  top: 50%;
  width: 6px;
  height: 14px;
  margin-top: -7px;
  cursor: ew-resize;
}

.vc-harness-frame__handle.is-left {
  left: -3px;
}

.vc-harness-frame__handle.is-right {
  right: -3px;
}

/* 双保险：X6 的 SVG 文字（端口 pinNo/定义、线色标注、绞接点编号）显式关掉选中，
   不依赖 user-select 的“父级 none 向下传播”行为在各内核中的差异 */
:deep(.x6-graph svg text) {
  user-select: none;
  -webkit-user-select: none;
}

.circuit-viewer__error {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  color: var(--vc-text-muted);
  font-size: 14px;
}

/* 选中态样式 - 电气绘图风格：蓝色虚线框 */
:deep(.x6-widget-selection-box) {
  border: 1.5px dashed #3b82f6;
  border-radius: 3px;
  background: rgba(59, 130, 246, 0.04);
}

:deep(.x6-widget-selection-inner) {
  border: none;
}

:deep(.x6-widget-selection-box.x6-widget-selection-edge) {
  border: none;
}

/* 缩放控制点：与选中框同色系（蓝色），覆盖插件默认的黑色 */
:deep(.x6-widget-transform) {
  border-color: #3b82f6;
}

:deep(.x6-widget-transform > div) {
  background-color: #ffffff;
  border: 1.5px solid #3b82f6;
  border-radius: 50%;
}

:deep(.x6-widget-transform > div:hover),
:deep(.x6-widget-transform-active > .x6-widget-transform-active-handle) {
  background-color: #3b82f6;
}

/* 高度锁定形状（绞接点 / 双绞线、保险丝）：只留左右两个手柄，
   四角与上下手柄藏掉 —— 它们的拖拽方向对这类节点无意义。 */
:deep(.x6-widget-transform--horizontal .x6-widget-transform-resize:not([data-position='left']):not([data-position='right'])) {
  display: none;
}

/* 左右手柄做成竖向短条，直观表达"只能往两边拉" */
:deep(.x6-widget-transform--horizontal .x6-widget-transform-resize[data-position='left']),
:deep(.x6-widget-transform--horizontal .x6-widget-transform-resize[data-position='right']) {
  border-radius: 3px;
}

/* 混合缩放（双绞线 / 绞接点）：四角等比 + 左右加宽，上下手柄无意义 —— 隐藏。
   注意 X6 只在 preserveAspectRatio=true 时才加 `no-orth-resize` 隐藏四边中点，
   混合模式关掉了该开关，所以要自己把 top / bottom 收掉。 */
:deep(.x6-widget-transform--hybrid .x6-widget-transform-resize[data-position='top']),
:deep(.x6-widget-transform--hybrid .x6-widget-transform-resize[data-position='bottom']) {
  display: none;
}

/* 连线悬停态 */
:deep(.x6-edge) {
  cursor: pointer;
}

:deep(.x6-edge:hover path) {
  stroke-width: 2.5 !important;
  filter: drop-shadow(0 0 2px rgba(0, 0, 0, 0.15));
}

/* 选中连线高亮：showEdgeSelectionBox 已关闭（不再画大矩形框），
   X6 会给选中边的 <g> 加 `x6-edge-selected` 类，这里用它给线本身加可见反馈，
   整束范围仍由自绘的 .vc-harness-frame 缩放框表达。颜色取与节点选中框一致的琥珀色。 */
:deep(.x6-edge-selected path) {
  stroke-width: 3 !important;
  filter: drop-shadow(0 0 3px rgba(245, 158, 11, 0.9));
}

/* 导线端点手柄：小圆点，常显（提示"端点在哪儿、可拖动"）。
   注意 X6 把 edge tool 渲染在画布容器的 <g class="x6-cell-tools" data-cell-id=…> 里，
   而不是导线自身的 <g> 内，所以无法用 `.x6-edge:hover .vc-edge-end` 这类链式选择器隐藏它。 */
:deep(.vc-edge-end) {
  transition: opacity 0.12s ease;
}

/* 手柄自身悬停时加重，提示可拖动 */
:deep(.vc-edge-end:hover) {
  stroke-width: 2.5;
}

/* 端口悬停态 */
:deep(.x6-port:hover circle) {
  r: 4;
  fill: #3b82f6;
  stroke: #2563eb;
}
</style>
