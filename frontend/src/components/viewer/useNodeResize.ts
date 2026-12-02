/**
 * 节点缩放域：Transform 插件的尺寸约束策略 + 「混合缩放」逐帧修正 + 句柄显隐。
 *
 * <p>从 `CircuitDiagramViewer.vue` 拆出（2026-10-15，行为不变）。`graph` 以 getter 注入
 * （viewer 里的 graph 是惰性创建的单例）；Transform 插件实例由本域创建并持有，
 * viewer 只负责 `graph.use(plugin)` 与卸载时清理。
 *
 * <p>四档策略（按 shape 分流，判定集中在 isAspectLockedShape / isHybridShape /
 * isHorizontalOnlyShape）：
 *  - 等比（符号类）：接地 / 对接插件 / 继电器 / 绞接点，只显示四角手柄；
 *  - 混合（双绞线 / 电源节点）：四角等比、左右只加宽 —— X6 的 `preserveAspectRatio`
 *    是 widget 级布尔开关，表达不了「角等比、边单向」，故关掉它、由 applyHybridResize
 *    在每帧 `node:resizing` 里按手柄方向自行修正尺寸；
 *  - 水平锁定（元件框 / 非完整模块 / 保险丝盒底板）：高度钉在当前高度，只放左右手柄；
 *  - 自由：其余形状（含单只保险丝符号）。
 */
import type { Graph, Node } from '@antv/x6'
import { Transform } from '@antv/x6'
import { MIN_RESIZE_SIZE } from './useHarness'

/**
 * 缩放时锁定长宽比的形状（电气符号类）。
 * 接地 / 对接插件 / 继电器 是符号图形，自由拉伸会严重失真，
 * 因此只显示四角控制点做等比缩放；
 * 模块类（主模块 / 部分展示主模块 / 保险丝盒）也是矩形框但不锁比例 —— 高度按设计口径固定，
 * 走下面的 HORIZONTAL_ONLY_SHAPES，只放左右手柄单独加宽。
 */
const ASPECT_LOCKED_SHAPES = new Set(['circle', 'circuit-ground', 'circuit-terminal', 'circuit-relay'])

/**
 * 「混合缩放」的形状：四角手柄**等比**、左右手柄**只加宽**（双绞线 / 绞接点、线束节点）。
 *
 * 这两种都是横向排布的符号：
 *  - 双绞线：整体放大时要保持线径与绞距的比例（不能压扁/拉高），
 *    但要容纳更长的线号、并列更多分支时又需要单独加宽；
 *  - 电源节点（`circuit-power`，一束并排导线、左端标线号）：等比缩放让线号与行距一起放大，
 *    水平缩放则只把每根导线拉长（行距/字号不变）——只加宽时高度必须钉死，
 *    否则行距会被 X6 的 bbox 口径一点点撑大。
 * 两者都要既能整体等比、又能单独加宽。
 *
 * ⚠️ X6 的 `preserveAspectRatio` 是 **widget 级别的布尔开关**：置 true 后所有手柄
 * 都强制等比，还会加 `no-orth-resize` 把左右手柄一并隐藏；置 false 则四角自由变形。
 * 因此它无法表达「角等比、边单向」。这里把它关掉，改由 `applyHybridResize()`
 * 在每帧 `node:resizing` 里按手柄方向自行修正尺寸。
 */
const HYBRID_SHAPES = new Set(['circuit-twisted', 'circuit-power'])

/**
 * 保险丝盒底板形状。与单只保险丝符号（`fuse_5a`…）是两回事：
 * 判定不能写成 `shape.startsWith('fuse_')` 一刀切，否则底板会被误锁成符号口径。
 */
const FUSE_BOX_SHAPE = 'fuse_box'

/**
 * 只能水平拉伸的形状：宽度自由、**高度锁定**。
 *
 * 元件框（含非完整模块）与保险丝盒的高度是设计口径（25mm / 26mm），竖向拉伸只会把
 * 框拉变形，所以 min/maxHeight 一律钳在节点当前高度上。锁的是「当前这个高度」而不是
 * 标准值：老图里存着 60/120 的盒子照旧保持原样，只是不能再往竖向拖。
 * 保险丝符号（fuse_5a…）不在其中，仍允许自由缩放。
 */
const HORIZONTAL_ONLY_SHAPES = new Set<string>([
  'circuit-component',
  'circuit-component-incomplete',
  FUSE_BOX_SHAPE,
])

/** 该形状是否等比缩放（四角手柄，长宽比恒定） */
function isAspectLockedShape(shape: string) {
  return ASPECT_LOCKED_SHAPES.has(shape)
}

/** 该形状是否混合缩放（四角等比 + 左右只加宽） */
function isHybridShape(shape: string) {
  return HYBRID_SHAPES.has(shape)
}

/** 该形状是否只允许水平方向放大（高度锁定） */
function isHorizontalOnlyShape(shape: string) {
  if (isHybridShape(shape)) return false
  return HORIZONTAL_ONLY_SHAPES.has(shape)
}

/** 高度锁死时用的钳制值：节点当前高度 */
function lockedHeight(node: Node) {
  return node.getSize().height
}

/** Transform 句柄容器的自定义类名：只保留左右两个控制点 */
const HORIZONTAL_WIDGET_CLASS = 'x6-widget-transform--horizontal'

/** Transform 句柄容器的自定义类名：四角等比 + 左右加宽，隐藏上下 */
const HYBRID_WIDGET_CLASS = 'x6-widget-transform--hybrid'

/** X6 缩放手柄方向（与手柄 DOM 的 `data-position` 取值一致） */
type ResizeDir =
  | 'top'
  | 'bottom'
  | 'left'
  | 'right'
  | 'top-left'
  | 'top-right'
  | 'bottom-left'
  | 'bottom-right'

/**
 * 水平方向的手柄要换成等价的**角方向**再调 `node.resize()`。
 *
 * X6 的 `Node.resize()` 对 `direction: 'left' | 'right'` 会直接丢弃传入的 height
 * （node.ts:242-246 `// Don't change height when resizing horizontally`），
 * 导致「把高度钉回起始值」的修正被吞掉。换成同锚定边的角方向即可生效：
 *   right → top-right（左下角固定）、left → bottom-left（右上角固定）。
 */
const HORIZONTAL_RESIZE_DIR: Partial<Record<ResizeDir, ResizeDir>> = {
  left: 'bottom-left',
  right: 'top-right',
}

/**
 * 一次缩放拖拽的上下文：起始尺寸、起始鼠标位置、被拖的手柄方向。
 *
 * 逐帧都以「起始值 + 鼠标位移」重算目标尺寸，而不是读 X6 本帧算出的尺寸 ——
 * 后者是 **bbox** 口径（含描边，比 size 大 1~2px），拿它当基准会让
 * 等比判断被这 2px 噪声带偏（拖角时甚至反向），且误差逐帧累积。
 */
let resizeSession: {
  id: string
  dir: ResizeDir
  width: number
  height: number
  x0: number
  y0: number
} | null = null

/**
 * mousedown 时暂存的会话。此时还不知道要缩放哪个节点（手柄不属于节点 DOM），
 * 等到首次 `node:resizing` 才能把 id 补上。
 */
let pendingSession: {
  dir: ResizeDir
  width: number
  height: number
  x0: number
  y0: number
} | null = null

/** 手柄方向 → 各轴的位移符号（与 X6 内部 prepareResizing 一致） */
function dirSigns(dir: ResizeDir) {
  let rx = 0
  let ry = 0
  for (const part of dir.split('-')) {
    if (part === 'left') rx = -1
    else if (part === 'right') rx = 1
    else if (part === 'top') ry = -1
    else if (part === 'bottom') ry = 1
  }
  return { rx, ry }
}

/**
 * 捕获阶段的 mousedown：记录本轮缩放的手柄方向与「尚未变形」的起始尺寸。
 *
 * 用捕获是为了抢在 Transform 插件的 `startResizing` 之前执行 —— 插件会读同一个
 * `data-position` 并立刻开启 batch，等它跑完 size 已经开始变了。
 */
function onResizeHandleMouseDown(e: MouseEvent, getGraph: () => Graph | null) {
  pendingSession = null
  const graph = getGraph()
  if (!graph) return
  const handle = (e.target as HTMLElement | null)?.closest?.('[data-position]') as
    | HTMLElement
    | null
  if (!handle) return
  const node = graph.getSelectedCells().find((cell) => cell.isNode()) as Node | undefined
  if (!node) return
  const { width, height } = node.getSize()
  // 与 Transform 内部同口径：snapToGrid(clientX, clientY) 得到本地坐标
  const p = graph.snapToGrid(e.clientX, e.clientY)
  pendingSession = {
    dir: handle.dataset.position as ResizeDir,
    width,
    height,
    x0: p.x,
    y0: p.y,
  }
}

/** 首次 `node:resizing` 时把 pending 会话与节点 id 绑定 */
function startResizeSession(node: Node) {
  if (!pendingSession) return
  resizeSession = { id: node.id, ...pendingSession }
  pendingSession = null
}

/** 缩放拖拽结束：清空上下文，避免残留影响下一次拖拽 */
function clearResizeSession() {
  resizeSession = null
  pendingSession = null
}

/**
 * 混合缩放的核心：在 X6 完成本帧 resize 之后，按手柄方向把尺寸改成我们算的值。
 *
 * `node:resizing` 由 Transform 插件在 `node.resize(...)` **之后**触发
 * （transform.ts:520-521），所以这里再 resize 一次即可覆盖本帧结果，不会递归。
 *
 * - 左右手柄：只加宽，高度恒为起始值
 * - 四角手柄：等比，以「相对变化更大的一维」为准，另一维按比例跟随
 *   （取大而非 X6 内置的取小 —— 取小在只沿单轴拖角时节点纹丝不动，像卡住）
 * - 上下手柄：已在 CSS 隐藏，走到这里直接忽略
 */
function applyHybridResize(node: Node, x: number, y: number) {
  const s = resizeSession
  if (!s || s.id !== node.id || !s.width || !s.height) return
  const { rx, ry } = dirSigns(s.dir)
  if (!rx && !ry) return

  const ratio = s.height / s.width
  const dw = (x - s.x0) * rx
  const dh = (y - s.y0) * ry
  let w: number
  let h: number

  if (rx !== 0 && ry === 0) {
    // 只加宽
    w = Math.max(MIN_RESIZE_SIZE, s.width + dw)
    h = s.height
  } else if (rx === 0) {
    return // 上下手柄：已隐藏，理论上不会走到
  } else {
    // 四角等比：位移占比更大的一维说了算，另一维按起始比例跟随
    const rw = Math.abs(dw) / s.width
    const rh = Math.abs(dh) / s.height
    if (rh > rw) {
      h = Math.max(MIN_RESIZE_SIZE, s.height + dh)
      w = Math.max(MIN_RESIZE_SIZE, h / ratio)
    } else {
      w = Math.max(MIN_RESIZE_SIZE, s.width + dw)
      h = Math.max(MIN_RESIZE_SIZE, w * ratio)
    }
  }

  const size = node.getSize()
  if (Math.abs(size.width - w) > 0.01 || Math.abs(size.height - h) > 0.01) {
    node.resize(w, h, { direction: HORIZONTAL_RESIZE_DIR[s.dir] ?? s.dir })
  }
}

/**
 * 按形状给 Transform 的 widget 容器打标记类，由 CSS 决定显示哪些手柄。
 *
 * Transform 插件在 `node:click` 里同步 render 出 widget（它的监听早于本文件注册），
 * 所以这里能直接取到容器。取不到也不会出错 —— 尺寸约束本身由
 * min/maxHeight 与 applyHybridResize 保证，这里纯粹是把无效手柄藏掉，
 * 避免"拖了没反应"的困惑。
 */
function markResizeWidget(node: Node, getGraph: () => Graph | null) {
  const widget = getGraph()?.container?.querySelector('.x6-widget-transform')
  if (!widget) return
  const shape = node.shape
  widget.classList.toggle(HORIZONTAL_WIDGET_CLASS, isHorizontalOnlyShape(shape))
  widget.classList.toggle(HYBRID_WIDGET_CLASS, isHybridShape(shape))
}

export function useNodeResize(getGraph: () => Graph | null) {
  /** Transform 插件实例（由本域创建，viewer 只负责 graph.use 与卸载清理） */
  let transformPlugin: Transform | null = null

  /**
   * 创建 Transform 插件（含全部尺寸约束策略）。
   * 调用方拿到实例后自行 `graph.use(plugin)`。
   */
  function createTransformPlugin() {
    transformPlugin = new Transform({
      resizing: {
        enabled: true,
        // 防止拖成 0 尺寸导致节点不可见、无法再选中；最小值须小于最窄的标准形状（对接插件宽 12）
        minWidth: 8,
        minHeight: (node) => (isHorizontalOnlyShape(node.shape) ? lockedHeight(node) : 8),
        // 高度锁定形状（元件框 / 非完整模块 / 保险丝盒）：上下都钳在当前高度 → 只能水平放大。
        // 其余形状不设上限，自由拉伸（双绞线走混合缩放，四角等比时需要改高度，不能钳）。
        maxHeight: (node) =>
          isHorizontalOnlyShape(node.shape) ? lockedHeight(node) : Number.MAX_SAFE_INTEGER,
        // 拖过最小尺寸时直接钳制，不翻转（默认 allowReverse 会让节点翻转后反向变大，很突兀）
        allowReverse: false,
        // 符号类节点等比缩放。双绞线不在其中 —— 它要「四角等比 + 左右加宽」，
        // X6 的等比开关区分不了手柄方向，交给 applyHybridResize() 逐帧修正。
        preserveAspectRatio: (node) => isAspectLockedShape(node.shape),
        autoScroll: true,
      },
      rotating: false,
    })
    return transformPlugin
  }

  /**
   * 清理缩放手柄。
   * X6 的 dispose 顺序是 model → view → 插件，而 Transform.clearWidgets 会先用
   * getCellById 判断节点是否存在，此刻已返回空、手柄 DOM 不会被移除（会残留成浮层），
   * 因此重绘前和卸载前都要显式清一次。
   */
  function clearResizeWidgets() {
    try {
      transformPlugin?.clearWidgets()
    } catch {
      /* noop */
    }
  }

  /** 卸载：清手柄并丢掉插件引用 */
  function disposeTransformPlugin() {
    clearResizeWidgets()
    transformPlugin = null
  }

  return {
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
    markResizeWidget: (node: Node) => markResizeWidget(node, getGraph),
    onResizeHandleMouseDown: (e: MouseEvent) => onResizeHandleMouseDown(e, getGraph),
  }
}
