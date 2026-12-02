/**
 * 线束（harness）域：整束选择/拖动、自绘缩放框、线号内联编辑。
 *
 * <p>从 `CircuitDiagramViewer.vue` 拆出（2026-10-14，行为不变）。线束在业务语义上是
 * **一个图元**，在 X6 里却是 N 条互相独立的自由点导线，因此整束选择、整束拖动、
 * 自绘缩放框都收敛在这一个模块里：
 *   - `selectHarnessGroup()` / `focusHarnessGroup()`：选中任意一根 → 整束一起选中；
 *   - `beginHarnessDrag()` + `syncHarnessDrag()`：拖动时把同一累计位移同步给同束其余导线；
 *   - 缩放框（四角等比 + 左右只加长）与 `refreshHarnessFrame()` / `scheduleHarnessFrame()`；
 *   - `attachHarnessEditor()`：双击线号就地编辑（同步 `data.wireNumber`）。
 *
 * <p>`graph` 以 getter 注入（viewer 里的 graph 是惰性创建的单例），避免循环依赖。
 */
import { ref } from 'vue'
import type { Graph } from '@antv/x6'

/** 缩放的最小尺寸（图坐标）：节点缩放与线束缩放共用同一口径 */
export const MIN_RESIZE_SIZE = 16

/** 线束缩放框的手柄方向：四角 + 左右（与节点缩放的 HYBRID_SHAPES 同一套手感） */
export const HARNESS_RESIZE_DIRS = [
  'top-left',
  'top-right',
  'bottom-left',
  'bottom-right',
  'left',
  'right',
] as const
export type HarnessResizeDir = (typeof HARNESS_RESIZE_DIRS)[number]

export function useHarness(
  getGraph: () => Graph | null,
  emit: (event: 'cell-click', info: { type: 'node' | 'edge'; data: Record<string, any> }) => void,
) {
  /**
   * 线束线号的「画布内联编辑」工具：**双击线号文字**即可就地修改。
   * - X6 内置 `edge-editor` 的默认 setText 只改 `labels[i].attrs.label.text`，不会同步 `data.wireNumber`；
   *   这里自定义 getText/setText，保证「画布上的线号」与「保存用的 `data.wireNumber`」始终一致。
   * - `labelAddable: false` → 双击线身不会新增第二个标签（线束每根线只有一个线号标签）。
   * - 提交后重新 emit `cell-click`，让右侧属性面板同步刷新成新线号。
   */
  const HARNESS_EDITOR_TOOL: any = {
    name: 'edge-editor',
    args: {
      labelAddable: false,
      attrs: {
        fontSize: 11,
        fontFamily: 'Arial, helvetica, sans-serif',
        color: '#111827',
        backgroundColor: '#ffffff',
      },
      getText({ cell, index }: any) {
        const idx = typeof index === 'number' && index >= 0 ? index : 0
        return String(cell.prop(`labels/${idx}/attrs/label/text`) ?? '')
      },
      setText({ cell, value, index }: any) {
        const idx = typeof index === 'number' && index >= 0 ? index : 0
        const text = value == null ? '' : String(value)
        // 只改文本，保留原有 label 样式（fontSize / fill / textAnchor）
        cell.prop(`labels/${idx}/attrs/label/text`, text)
        cell.setData(
          { ...(cell.getData() || {}), wireNumber: text, label: text, name: text },
          { overwrite: true },
        )
        emit('cell-click', {
          type: 'edge',
          data: {
            source: cell.getSource(),
            target: cell.getTarget(),
            labels: cell.getLabels(),
            ...(cell.getData() || {}),
            id: cell.id,
          },
        })
      },
    },
  }

  /** 给线束横线挂「双击线号内联编辑」工具（幂等） */
  function attachHarnessEditor(edge: any) {
    if (!edge || typeof edge.addTools !== 'function') return
    if (typeof edge.hasTool === 'function' && edge.hasTool('edge-editor')) return
    edge.addTools([HARNESS_EDITOR_TOOL])
  }

  /* ---------------------------------------------------------------------------
   * 整束选择 / 整束拖动
   *
   * 不额外处理的话：点击只会选中被点中的那一根；X6 原生「拖边」只对被拖的
   * 那一条生效（`EdgeView.dragEdge()` 里是单条 `cell.translate()`），其余各根留在原地。
   * 用累计位移（而不是逐次增量）是为了不丢第一段位移：X6 在第一次 mousemove
   * 就已移动被拖的那条。
   * ------------------------------------------------------------------------- */
  let harnessSelecting = false
  /** 线束线拖拽状态：origin=按下时的图坐标，dx/dy=已同步给同束其余导线的位移 */
  const harnessDragState = new WeakMap<object, { originX: number; originY: number; dx: number; dy: number }>()

  /** 是否为线束横线（`addHarness()` 生成的自由点导线） */
  function isHarnessEdge(edge: any): boolean {
    return edge?.isEdge?.() === true && (edge.getData?.() as any)?.isHarness === true
  }

  /** 同束导线（按 `data.harnessId` 分组）；非线束返回空数组 */
  function harnessSiblings(edge: any): any[] {
    const graph = getGraph()
    if (!graph || !isHarnessEdge(edge)) return []
    const groupId = (edge.getData() as any)?.harnessId
    return graph.getEdges().filter((e: any) => (e.getData?.() as any)?.harnessId === groupId)
  }

  /** 选中线束中的任意一根 → 把整束一起选上（X6 的选择拖动/批量删除都是按选中集合生效） */
  function selectHarnessGroup(edge: any) {
    const graph = getGraph()
    if (!graph || harnessSelecting) return
    const group = harnessSiblings(edge)
    if (group.length <= 1) return
    const selected = graph.getSelectedCells()
    if (group.every((e: any) => selected.includes(e))) return
    harnessSelecting = true
    try {
      // graph.select() 依赖 Selection 的 multiple 选项；该选项已开启（见 graph.use(new Selection)）
      graph.select(group as any)
    } finally {
      harnessSelecting = false
    }
  }

  /**
   * 按下线束横线：若该根还不在选中集合里，先把选择收敛到整束。
   * 这样拖动开始时选择框 = 整束范围（与「拖任意一根都整束移动」的语义一致）；
   * 已经在选中集合里（例如整束已选、或多选里含它）则不动，避免打断多选拖动。
   */
  function focusHarnessGroup(edge: any) {
    const graph = getGraph()
    if (!graph) return
    const group = harnessSiblings(edge)
    if (group.length <= 1) return
    if (graph.getSelectedCells().includes(edge)) return
    graph.resetSelection(group as any)
  }

  /** 按下线束横线：记录起点，作为后续累计位移的原点 */
  function beginHarnessDrag(edge: any, x: number, y: number) {
    if (!isHarnessEdge(edge)) return
    focusHarnessGroup(edge)
    harnessDragState.set(edge, { originX: x, originY: y, dx: 0, dy: 0 })
  }

  /** 拖动线束横线：把「按下点 → 当前位置」的累计位移同步给同束其余导线 */
  function syncHarnessDrag(edge: any, x: number, y: number) {
    const state = harnessDragState.get(edge)
    if (!state) return
    const dx = x - state.originX
    const dy = y - state.originY
    const stepX = dx - state.dx
    const stepY = dy - state.dy
    if (stepX === 0 && stepY === 0) return
    harnessSiblings(edge).forEach((other: any) => {
      if (other !== edge) other.translate(stepX, stepY)
    })
    state.dx = dx
    state.dy = dy
  }

  /** 松开线束横线：清除拖拽状态 */
  function endHarnessDrag(edge: any) {
    harnessDragState.delete(edge)
  }

  /* ==================== 线束整束缩放（四角等比 + 左右只加长） ==================== */

  /**
   * X6 只为**节点**出缩放手柄，线束是一组 `data.harnessId` 相同的独立导线（`addHarness()`），
   * 拿不到 Transform 的手柄，所以这里自绘一套。几何口径与节点缩放保持一致
   * （见 viewer 的 `applyHybridResize()`：一律用「起始值 + 指针位移」重算，不复用 X6 的中间值）。
   *
   *   - 四角：**等比** —— 线长与行距按同一比例缩放，锚定对角；
   *   - 左右：**只加长** —— 行距不变（线号不会被拉散），锚定对边；
   *   - 上下：不提供 —— 把一束线单独拉"厚"没有实际意义，只会让线号行距失真。
   */

  /** 当前挂着缩放框的线束（束内导线 id）；空数组 = 不显示 */
  let harnessFrameIds: string[] = []

  /** 缩放框在「画布容器内」的像素位置；null 表示不渲染 */
  const harnessFrameRect = ref<{
    left: number
    top: number
    width: number
    height: number
  } | null>(null)

  /**
   * 线束横线的「自由点」端点。
   * 两端都挂在别处（节点连接桩 / 另一条导线）的端点不参与缩放 —— 它们要保持吸附关系，
   * 跟着一起动反而会把线从节点上拽下来。
   */
  function freeEndPoint(endpoint: any): { x: number; y: number } | null {
    if (!endpoint || typeof endpoint.x !== 'number' || typeof endpoint.y !== 'number') return null
    return { x: endpoint.x, y: endpoint.y }
  }

  /** 一束线的包围盒（图坐标）：由各根的自由点端点求得；无可缩放端点时返回 null */
  function harnessBounds(edges: any[]): { x: number; y: number; w: number; h: number } | null {
    let minX = Number.POSITIVE_INFINITY
    let minY = Number.POSITIVE_INFINITY
    let maxX = Number.NEGATIVE_INFINITY
    let maxY = Number.NEGATIVE_INFINITY
    for (const edge of edges) {
      for (const p of [freeEndPoint(edge.getSource?.()), freeEndPoint(edge.getTarget?.())]) {
        if (!p) continue
        minX = Math.min(minX, p.x)
        maxX = Math.max(maxX, p.x)
        minY = Math.min(minY, p.y)
        maxY = Math.max(maxY, p.y)
      }
    }
    if (!Number.isFinite(minX)) return null
    return { x: minX, y: minY, w: maxX - minX, h: maxY - minY }
  }

  /** 图坐标 → 「相对画布容器」的像素框（与 X6 挂在本容器上的手柄同一坐标系） */
  function toContainerRect(rect: { x: number; y: number; w: number; h: number }) {
    const graph = getGraph()
    if (!graph) return null
    const a = graph.localToClient(rect.x, rect.y)
    const b = graph.localToClient(rect.x + rect.w, rect.y + rect.h)
    const box = graph.container.getBoundingClientRect()
    return { left: a.x - box.left, top: a.y - box.top, width: b.x - a.x, height: b.y - a.y }
  }

  /**
   * 重算缩放框位置。缩放比例 / 平移 / 拖动线束 / 改端点之后都必须调用，
   * 否则框会停在原地（X6 的画布变换与 cell 位置都不在 Vue 的响应式里）。
   */
  function refreshHarnessFrame() {
    const graph = getGraph()
    if (!graph || !harnessFrameIds.length) {
      harnessFrameRect.value = null
      return
    }
    const edges = harnessFrameIds
      .map((id) => graph.getCellById(id))
      .filter((cell) => !!cell) as any[]
    const bounds = edges.length ? harnessBounds(edges) : null
    if (!bounds) {
      // 线束被删除 / 清空画布：自动收起
      harnessFrameIds = []
      harnessFrameRect.value = null
      return
    }
    harnessFrameRect.value = toContainerRect(bounds)
  }

  /**
   * 缩放框重算的**帧合并**入口。
   *
   * <p>`edge:moving` 等逐帧路径一帧内可能触发多次，而 {@link toContainerRect} 里的
   * `getBoundingClientRect` 会强制布局 —— 同一帧内多次强制布局是拖动卡顿的隐形来源。
   * 合并到帧末只算一次；一次性路径（松手、端点改接、平移缩放）仍走同步
   * {@link refreshHarnessFrame}，行为与合并前无差别。
   */
  let harnessFrameScheduled = false
  function scheduleHarnessFrame() {
    if (harnessFrameScheduled || !harnessFrameIds.length) return
    harnessFrameScheduled = true
    requestAnimationFrame(() => {
      harnessFrameScheduled = false
      refreshHarnessFrame()
    })
  }

  /** 显示线束缩放框（传空数组即隐藏） */
  function showHarnessFrame(edges: any[]) {
    harnessFrameIds = edges.map((edge) => edge.id)
    refreshHarnessFrame()
  }

  /**
   * 一次线束缩放的上下文：起始包围盒 + 不动的锚点 + 各根的起始端点。
   *
   * 端点快照必须逐帧从「起始值」重算：若拿当前端点做基准，每帧的累积误差
   * 会让线长/行距越拖越飘（与 viewer 的 `applyHybridResize` 同一个坑）。
   */
  let harnessResizeSession: {
    dir: HarnessResizeDir
    base: { x: number; y: number; w: number; h: number }
    anchor: { x: number; y: number }
    start: { x: number; y: number }
    items: Array<{
      edge: any
      source: { x: number; y: number } | null
      target: { x: number; y: number } | null
    }>
  } | null = null

  /** 本次拖拽按下的那个手柄（松手时用来释放指针捕获） */
  let harnessResizeHandleEl: HTMLElement | null = null

  /** 手柄按下：记录起始包围盒与各根端点，接管后续指针事件 */
  function onHarnessHandleDown(e: PointerEvent, dir: HarnessResizeDir) {
    const graph = getGraph()
    if (!graph) return
    // 必须拦截：否则这一下会被 X6 视作「空白处按下」→ 立即取消选择并开始平移画布
    e.preventDefault()
    e.stopPropagation()
    const edges = harnessFrameIds.map((id) => graph.getCellById(id) as any).filter((c) => !!c)
    const base = edges.length ? harnessBounds(edges) : null
    if (!base) return

    harnessResizeSession = {
      dir,
      base,
      // 锚点 = 不动的那个角 / 那条边：拖左边锚右边、拖上边锚下边
      anchor: {
        x: dir.includes('left') ? base.x + base.w : base.x,
        y: dir.includes('top') ? base.y + base.h : base.y,
      },
      start: { x: e.clientX, y: e.clientY },
      items: edges.map((edge) => ({
        edge,
        source: freeEndPoint(edge.getSource()),
        target: freeEndPoint(edge.getTarget()),
      })),
    }

    const el = e.currentTarget as HTMLElement
    harnessResizeHandleEl = el
    try {
      el.setPointerCapture(e.pointerId)
    } catch {
      /* 指针已释放（极短点击）：忽略 */
    }
    // 移动/松开绑在 window 的**捕获阶段**，而不是绑在手柄元素上：
    //   ① 手柄只有 8px，指针一旦滑出去，绑在元素上的 pointermove 就再也收不到了；
    //   ② setPointerCapture 在某些输入路径下会失败，绑 window 可以兜住这条链路；
    //   ③ 捕获阶段还能抢在 X6 的画布监听之前 stopPropagation，
    //      避免拖手柄时把画布/内容一起拖动（合成事件路径下体会不到，真实鼠标下会）。
    window.addEventListener('pointermove', onHarnessHandleMove, true)
    window.addEventListener('pointerup', onHarnessHandleUp, true)
    window.addEventListener('pointercancel', onHarnessHandleUp, true)
  }

  /** 手柄拖动：按方向算出缩放比，套用到束内每根的自由点端点 */
  function onHarnessHandleMove(e: PointerEvent) {
    const graph = getGraph()
    const session = harnessResizeSession
    if (!session || !graph) return
    // 捕获阶段拦下：别让画布拿到这些 pointermove
    e.preventDefault()
    e.stopPropagation()
    // 指针位移是视口像素，画布可能已缩放（fitContent / 滚轮），换算回图坐标
    const zoom = graph.zoom() || 1
    const dx = (e.clientX - session.start.x) / zoom
    const dy = (e.clientY - session.start.y) / zoom
    const sx0 = session.dir.includes('right') ? 1 : session.dir.includes('left') ? -1 : 0
    const sy0 = session.dir.includes('bottom') ? 1 : session.dir.includes('top') ? -1 : 0
    const base = session.base
    let sx: number
    let sy: number

    if (sy0 === 0) {
      // 左右手柄：只加长，行距（框高）保持不变
      sx = (base.w + dx * sx0) / (base.w || 1)
      sy = 1
    } else {
      // 四角：等比，取「相对变化更大的一维」为基准 —— 与 X6 内置等比（取小）相反，
      // 只沿单轴拖角时也一定有反应，手感与双绞线/线束节点的混合缩放一致
      const rw = base.w ? Math.abs(dx * sx0) / base.w : 0
      const rh = base.h ? Math.abs(dy * sy0) / base.h : 0
      sx =
        rh > rw
          ? (base.h + dy * sy0) / (base.h || 1)
          : (base.w + dx * sx0) / (base.w || 1)
      sy = sx
    }

    if (sy0 === 0) {
      // 只加长：宽度不小于 MIN_RESIZE_SIZE，高度不动
      sx = Math.max(sx, MIN_RESIZE_SIZE / Math.max(base.w, 1))
      sy = 1
    } else {
      const scale = Math.max(
        sx,
        MIN_RESIZE_SIZE / Math.max(base.w, 1),
        MIN_RESIZE_SIZE / Math.max(base.h, 1),
      )
      sx = scale
      sy = scale
    }

    applyHarnessScale(session, sx, sy)
  }

  /** 把缩放比套用到束内每根线上（锚点不动，整体缩放） */
  function applyHarnessScale(
    session: NonNullable<typeof harnessResizeSession>,
    sx: number,
    sy: number,
  ) {
    const graph = getGraph()
    if (!graph) return
    const { anchor, items } = session
    const mapX = (v: number) => anchor.x + (v - anchor.x) * sx
    const mapY = (v: number) => anchor.y + (v - anchor.y) * sy
    graph.batchUpdate(() => {
      for (const item of items) {
        if (item.source) item.edge.setSource({ x: mapX(item.source.x), y: mapY(item.source.y) })
        if (item.target) item.edge.setTarget({ x: mapX(item.target.x), y: mapY(item.target.y) })
      }
    })
    refreshHarnessFrame()
  }

  /** 手柄松开：释放指针捕获并清空上下文 */
  function onHarnessHandleUp(e: PointerEvent) {
    try {
      harnessResizeHandleEl?.releasePointerCapture?.(e.pointerId)
    } catch {
      /* 未捕获 / 已释放：忽略 */
    }
    harnessResizeHandleEl = null
    window.removeEventListener('pointermove', onHarnessHandleMove, true)
    window.removeEventListener('pointerup', onHarnessHandleUp, true)
    window.removeEventListener('pointercancel', onHarnessHandleUp, true)
    harnessResizeSession = null
    refreshHarnessFrame()
  }

  return {
    // 模板绑定
    harnessFrameRect,
    HARNESS_RESIZE_DIRS,
    // 整束选择 / 拖动
    isHarnessEdge,
    harnessSiblings,
    selectHarnessGroup,
    focusHarnessGroup,
    beginHarnessDrag,
    syncHarnessDrag,
    endHarnessDrag,
    // 缩放框
    showHarnessFrame,
    refreshHarnessFrame,
    scheduleHarnessFrame,
    onHarnessHandleDown,
    // 线号内联编辑
    attachHarnessEditor,
  }
}
