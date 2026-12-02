/**
 * 线附着域：导线端点手柄的增删、端点吸附到另一条导线时的落点锚点、后端折点的解除钉住。
 *
 * <p>从 `CircuitDiagramViewer.vue` 拆出（2026-10-15，行为不变）。`graph` 以 getter 注入
 * （viewer 里的 graph 是惰性创建的单例）。
 *
 * <p>三件事住在这一域：
 *  1. **端点手柄同步**（`syncEdgeEndTools`）：除绞接点外都挂 source/target-arrowhead；
 *     双色线副边不挂（否则两条边手柄叠在同一位置，会把内层线单独拖走、双色线被「撕裂」）。
 *  2. **导线→导线落点**（`applyWireAttachAnchor`）：X6 只为「连到节点」的端点提供锚点，
 *     连到另一条导线上时用默认 0.5（正中点）→ 所有接上去的线都挤在中间。这里按
 *     「路径上离落点最近处的比例」记一个自定义锚点，重绘后仍落在同一处。
 *  3. **解除后端折点钉住**（`releasePinnedVertices`）：折点只是初值不是硬约束，
 *     用户开始移动端点或节点时恢复自动路由，再清空 vertices。
 *
 * <p><b>拖拽期间绝不能增删 tool</b>：X6 的端点拖拽监听挂在 tool 元素上，
 * `View.remove()` 会连带摘掉 tool 在 document 上的监听，端点就再也不跟随鼠标。
 * 所以拖拽期间只登记（`pendingToolSync`），松手后统一补（`flushEdgeToolSync`）。
 */
import { Graph, Point } from '@antv/x6'
import type { Graph as GraphType } from '@antv/x6'
import { routerForEdge } from '@/utils/edge-router'
import { releaseNodePinnedRoutes, releasePinnedRoute } from '@/utils/edge-routing-state'

export interface WireAttachDeps {
  /** 收起直线辅助浮层（鼠标松手兜底，住在直线辅助域） */
  clearStraightGuides: () => void
  /** 端点吸到双色线副边上时改接主边（住在双色线域） */
  retargetAttachToPairMain: (edge: any, type: 'source' | 'target') => void
  /** 是否双色线副边（住在双色线域） */
  isDualSubEdge: (edge: any) => boolean
}

/**
 * 导线两端的拖拽手柄（X6 内建 edge tool：source-arrowhead / target-arrowhead）。
 *
 * 没有这两个 tool，X6 不会渲染任何带 `data-terminal` 的可拖端点元素：
 * 端点拖不动 → 也就无法把一条导线接到另一条导线上做 T 形分支。
 * 默认透明（CSS `.vc-edge-end`），鼠标悬停到导线上才显形，避免满屏小圆点。
 */
/** 手柄大小维持原来的 5 单位（外观不变：白底蓝环）。
 *  仅额外声明 `pointer-events: all` + `cursor: move`——不改外观，只保证整个圆盘都是可抓区域。 */
const EDGE_END_HANDLE_PATH = 'M 5 0 A 5 5 0 1 1 -5 0 A 5 5 0 1 1 5 0 Z'
const EDGE_END_HANDLE_ATTRS = {
  class: 'vc-edge-end',
  d: EDGE_END_HANDLE_PATH,
  fill: '#ffffff',
  stroke: '#1e40af',
  'stroke-width': 1.5,
  'pointer-events': 'all',
  cursor: 'move',
}
const EDGE_END_TOOLS = [
  { name: 'source-arrowhead', args: { attrs: { ...EDGE_END_HANDLE_ATTRS } } },
  { name: 'target-arrowhead', args: { attrs: { ...EDGE_END_HANDLE_ATTRS } } },
]

/**
 * 「导线端点接到另一条导线上」的落点锚点。
 *
 * X6 只为「连到节点」的端点提供锚点，连到**另一条导线**上时用的是 `edgeAnchor: 'ratio'`
 * 默认值 0.5 —— 也就是那条导线的**正中点**。于是所有接上去的导线都挤在中间，
 * 端点位置也不受用户控制。
 *
 * 这里注册一个按「落点比例」定位的锚点：用户把端点拖到目标导线的哪个位置，
 * 就记下那个位置在这条导线上的比例，重绘（含线束改行距/缩放）后依然落在同一处。
 * 兜底用「离另一端最近的点」，任意情况下都会返回一个合法坐标。
 *
 * 注意：名字保留 `harnessAttachRatio`（最初只为线束横线而加），
 * 因为**已保存的图数据里就是这个锚点名**，改名会让老数据失去落点。
 */
const HARNESS_ANCHOR_NAME = 'harnessAttachRatio'

export function useWireAttach(getGraph: () => GraphType | null, deps: WireAttachDeps) {
  /** 幂等注册（HMR 重载模块时会再次执行）：先摘掉旧实现再注册，避免 "already registered" */
  function registerHarnessAttachAnchor() {
    Graph.unregisterEdgeAnchor(HARNESS_ANCHOR_NAME)
    Graph.registerEdgeAnchor(
      HARNESS_ANCHOR_NAME,
      ((view: any, _magnet: any, ref: any, args: any) => {
        const ratio = Number(args?.ratio)
        if (Number.isFinite(ratio)) {
          const point = view.getPointAtRatio(Math.min(1, Math.max(0, ratio)))
          if (point) return point
        }
        return view.getClosestPoint(ref) || view.getPointAtRatio(0.5) || new Point()
      }) as any,
    )
  }

  /**
   * 指针跟踪：X6 把「导线端点吸附到某条导线上」时的落点坐标丢掉了（只留 `{ cell }`），
   * 所以自己记一份指针的图坐标，端点改接完成时用它换算落点比例。
   * 捕获阶段监听（X6 的连线拖拽也在 document 上挂监听），保证先拿到坐标。
   */
  let pointerLocal: { x: number; y: number } | null = null
  let pointerDown = false
  let pointerTrackingReady = false
  /** 正在拖拽的「导线 → 导线」端点：拖拽结束后按最终指针位置补记落点 */
  let pendingHarnessDrop: { edge: any; type: 'source' | 'target' } | null = null
  /**
   * 正在拖拽端点手柄（X6 的 source/target arrowhead tool）的那条导线。
   *
   * X6 的端点拖拽事件是挂在 **tool 元素**上的（mousedown → document mousemove/mouseup）。
   * 拖拽过程中一旦增删 tool，`View.remove()` 会连带把 tool 在 document 上的监听摘掉，
   * 端点就再也不跟随鼠标、松手也不生效 —— 表现就是「碰到别的连线后卡住」。
   * 因此拖拽期间只登记待同步的边，等松手后再真正增删 tool。
   */
  let draggingEdgeHandle: any = null
  /** 拖拽期间被挂起的端点手柄同步（松手后统一补） */
  const pendingToolSync = new Set<any>()
  /** 拖拽开始时的端点快照：用于判断拖拽是否真的改了端点（空白处松手 X6 会原样回退） */
  let draggingEdgeInitialTerminal = ''
  /**
   * 正在被用户拖动端点的**后端折点导线**（router=normal 且有 vertices）。
   *
   * ⚠️ 不能复用上面的 `draggingEdgeHandle`：它靠元素上的 `data-terminal` 识别，而 X6 的
   * 端点手柄实际用的是 `data-tool-name="source-arrowhead" / "target-arrowhead"`
   * （实测 `[data-terminal]` 命中数为 0，即那个分支在真机上从不进入）。
   * 这里按真实属性单独识别，且**只**用于「解除后端折点的钉住」，不改动既有的 T 形分支逻辑。
   */
  let draggingPinnedEdge: any = null

  function setupHarnessAttachTracking() {
    // 全局只需挂一次（组件重新挂载时不重复注册 document 监听）
    if (pointerTrackingReady) return
    pointerTrackingReady = true
    const remember = (e: MouseEvent) => {
      const graph = getGraph()
      if (!graph) return
      pointerLocal = graph.clientToLocal(e.clientX, e.clientY)
    }
    document.addEventListener(
      'mousemove',
      (e) => {
        remember(e)
      },
      true,
    )
    document.addEventListener(
      'mousedown',
      (e) => {
        remember(e)
        pointerDown = true
        // 直接按住端点手柄开拖：
        // 1) 登记「正在拖端点」，避免拖拽期间增删 tool 打断拖拽（见 draggingEdgeHandle 注释）；
        // 2) X6 只在吸附目标变化时才改端点，「在同一条导线上滑动落点」这种拖动不会触发端点变更，
        //    所以要在松手时按最终指针位置补记落点。
        const graph = getGraph()
        if (graph) {
          const el = e.target as Element | null
          const terminalType = el?.getAttribute?.('data-terminal')
          const cellId = el?.closest?.('[data-cell-id]')?.getAttribute?.('data-cell-id')
          if ((terminalType === 'source' || terminalType === 'target') && cellId) {
            const cell = graph.getCellById(cellId)
            if (cell?.isEdge?.() === true) {
              draggingEdgeHandle = cell
              draggingEdgeInitialTerminal = JSON.stringify(cell[terminalType] ?? null)
              if (wireAttachInfo(cell, terminalType).onWire) {
                pendingHarnessDrop = { edge: cell, type: terminalType }
              }
            }
          }
          // X6 端点手柄的真实标记是 data-tool-name（不是 data-terminal），
          // 按它识别「用户正在拖哪条线的端点」，供 releasePinnedVertices 判定使用。
          const toolName = el?.getAttribute?.('data-tool-name') || ''
          if (toolName === 'source-arrowhead' || toolName === 'target-arrowhead') {
            const handleCellId = el?.getAttribute?.('data-cell-id')
            const handleCell = handleCellId ? graph.getCellById(handleCellId) : null
            if (handleCell?.isEdge?.() === true) {
              draggingPinnedEdge = handleCell
            }
          }
        }
      },
      true,
    )
    document.addEventListener(
      'mouseup',
      (e) => {
        remember(e)
        pointerDown = false
        // 松手即收起直线辅助浮层：单拖走 node:moved，多选拖动（Transform）不会派发它，
        // 因此在这里统一兜底，保证任何一种拖动结束方式都能收起
        deps.clearStraightGuides()
        const drop = pendingHarnessDrop
        const dragged = draggingEdgeHandle
        const initialTerminal = draggingEdgeInitialTerminal
        pendingHarnessDrop = null
        draggingEdgeHandle = null
        draggingEdgeInitialTerminal = ''
        // 松手：后端折点的拖拽上下文一并清掉（释放本身在 edge:change:* 里已按需完成）
        draggingPinnedEdge = null
        // 放到下一个任务执行：捕获阶段比 X6 的 document mouseup 先跑，
        // 此刻端点还没定下来、拖拽也还没结束，不能动 tool。
        if (drop || pendingToolSync.size || dragged) {
          window.setTimeout(() => {
            // 端点和按下时一模一样 → 这次拖拽没改变端点（例如在空白处松手被 X6 回退），
            // 此时不能按松手位置重算落点，否则端点会被拉到导线的最近一端
            if (drop && JSON.stringify(drop.edge[drop.type] ?? null) !== initialTerminal) {
              applyWireAttachAnchor(drop.edge, drop.type)
            }
            flushEdgeToolSync()
            if (dragged) syncEdgeEndTools(dragged)
          }, 0)
        }
      },
      true,
    )
  }

  /**
   * 端点是否落在**另一条导线**上（线束横线或普通导线都算），以及它的 terminal
   */
  function wireAttachInfo(edge: any, type: 'source' | 'target') {
    const graph = getGraph()
    const term = edge?.[type]
    const cell = term.cell && graph ? graph.getCellById(term.cell) : null
    const onWire = !!cell && cell.isEdge?.() === true && cell.id !== edge?.id
    return { term, cell, onWire }
  }

  /**
   * 按「当前指针位置」把端点落点记成目标导线上的比例（0~1）。
   * 端点不在导线上时撤掉自定义锚点，回到 X6 默认行为（连节点 → 连接桩）。
   */
  function applyWireAttachAnchor(edge: any, type: 'source' | 'target') {
    deps.retargetAttachToPairMain(edge, type)
    const { term, cell, onWire } = wireAttachInfo(edge, type)
    if (!term) return
    if (!onWire) {
      if (term.anchor?.name === HARNESS_ANCHOR_NAME) edge.prop(`${type}/anchor`, null)
      return
    }
    if (!pointerLocal) return
    const graph = getGraph()
    // 连到导线上的端点在运行时是 EdgeView（getClosestPointRatio 只存在于它上面），
    // 而 findViewByCell 的静态类型是 CellView，故此处放开类型
    const view = graph?.findViewByCell(cell) as any
    if (!view || typeof view.getClosestPointRatio !== 'function') return
    // 用「路径上离落点最近处」的比例：折线（正交路由）也能落在用户松手的位置附近；
    // 取 6 位小数（远超需要），避免把 0.5196493612753379 这种超长小数写进图数据
    const ratio = Number(view.getClosestPointRatio(pointerLocal).toFixed(6))
    const anchor = term.anchor
    if (anchor?.name === HARNESS_ANCHOR_NAME && Math.abs(Number(anchor.args?.ratio) - ratio) < 1e-3) {
      return
    }
    edge.prop(`${type}/anchor`, { name: HARNESS_ANCHOR_NAME, args: { ratio } })
  }

  /**
   * 同步「导线 → 导线」这一端：
   * - 端点落在另一条导线上且正在拖拽：先按当前指针位置记一次，拖拽结束时再按松手位置修正；
   * - 端点已离开导线（改接到节点/连接桩）：撤掉自定义锚点，回到 X6 默认行为；
   * - 加载/回显（没有拖拽）：保持已保存的落点不动。
   */
  function syncWireAttachAnchor(edge: any, type: 'source' | 'target') {
    deps.retargetAttachToPairMain(edge, type)
    const { term, onWire } = wireAttachInfo(edge, type)
    if (!term) return
    if (!onWire) {
      applyWireAttachAnchor(edge, type)
      return
    }
    if (!pointerDown) return
    pendingHarnessDrop = { edge, type }
    applyWireAttachAnchor(edge, type)
  }

  /** 把拖拽期间挂起的端点手柄同步一次性补上（必须在拖拽结束后调用） */
  function flushEdgeToolSync() {
    if (!pendingToolSync.size) return
    const edges = Array.from(pendingToolSync)
    pendingToolSync.clear()
    edges.forEach((edge) => syncEdgeEndTools(edge))
  }

  /** 端点所属 cell（terminal 可以是 string 或 { cell }） */
  function edgeEndCell(end: any): any {
    const graph = getGraph()
    const id = typeof end === 'string' ? end : end?.cell
    return id && graph ? graph.getCellById(id) : null
  }

  /**
   * 该端点是否落在「交接处」——绞接点（原生 circle）或另一条导线（T 形分支）。
   *
   * 只有绞接点不挂端点手柄：那里是电气汇流点，再叠一个可拖的圆点既多余又容易误拖。
   * **接到导线上的端点必须保留手柄**（线束横线、普通导线的 T 形分支都一样）：
   * 否则「拖端点碰到另一条线」吸附上去之后就再也拖不开了。
   */
  function isJunctionEnd(end: any): boolean {
    const cell = edgeEndCell(end)
    if (!cell) return false
    return cell.shape === 'circle'
  }

  /**
   * 解除「后端下发的正交折点」的钉住状态，把走线权交还给 orth 路由。
   *
   * <p>后端确定性布局会为每条导线算好折点（`edges[].vertices`），前端按原样渲染 —— 这让
   * 「生成出来」的图自带整齐的正交通道。但 X6 把 `vertices` 当作**必经路点**：只要折点还在，
   * 用户拖动端点后导线依然被锁在这几个点上，表现为「拖不直、只能拖到一部分」。
   *
   * <p>折点只是初值。用户首次移动节点或端点时即恢复自动路由，不能延迟到松手后；
   * 模块插头仍走带方向约束的 manhattan 避障路由，其余端点使用 orth。
   */
  function releasePinnedVertices(edge: any) {
    const graph = getGraph()
    if (!graph || !edge) return
    releasePinnedRoute(edge, routerForEdge(graph, edge.getSource(), edge.getTarget()))
  }

  function releaseNodePinnedVertices(node: any) {
    const graph = getGraph()
    releaseNodePinnedRoutes(graph, node, (source, target) => routerForEdge(graph, source, target))
  }

  /**
   * 按两端实际情况同步端点手柄（增/删都处理，可重复调用）：
   * 除绞接点外都挂手柄（节点/连接桩、线束横线、普通导线上的 T 形分支）。
   */
  function syncEdgeEndTools(edge: any) {
    const graph = getGraph()
    if (!edge || typeof edge.addTools !== 'function' || !graph) return
    // 端点手柄正在被拖拽时不能增删 tool：X6 的拖拽监听挂在 tool 上，
    // 移除 tool 会连带摘掉 document 上的 mousemove/mouseup，端点会立刻「卡住」
    // 不再跟随鼠标（见 draggingEdgeHandle 注释）。这里只登记，松手后再补。
    if (draggingEdgeHandle) {
      pendingToolSync.add(edge)
      return
    }
    // 双色线副边不挂端点手柄：它是主边的内层色线，端点/折点全随主边走（见 syncDualSubFrom）。
    // 否则两条边的手柄叠在同一个位置，抓到副边那个就会把内层线单独拖走，双色线被「撕裂」。
    const isSub = deps.isDualSubEdge(edge)
    // 线束的每根横线同样挂端点手柄：拖动端点即可单独调整该根线的位置/长度
    // （拖动线身仍按整束一起移动，见 beginHarnessDrag）
    const wantSource = !isSub && !isJunctionEnd(edge.getSource())
    const wantTarget = !isSub && !isJunctionEnd(edge.getTarget())
    const hasSource = typeof edge.hasTool === 'function' && edge.hasTool('source-arrowhead')
    const hasTarget = typeof edge.hasTool === 'function' && edge.hasTool('target-arrowhead')

    const toAdd: any[] = []
    if (wantSource && !hasSource) toAdd.push(EDGE_END_TOOLS[0])
    if (wantTarget && !hasTarget) toAdd.push(EDGE_END_TOOLS[1])
    if (toAdd.length) edge.addTools(toAdd)

    if (!wantSource && hasSource && typeof edge.removeTool === 'function') {
      edge.removeTool('source-arrowhead')
    }
    if (!wantTarget && hasTarget && typeof edge.removeTool === 'function') {
      edge.removeTool('target-arrowhead')
    }

    // 「端点连到另一条导线上」的那一端：保持手柄 + 记住用户放下的落点
    syncWireAttachAnchor(edge, 'source')
    syncWireAttachAnchor(edge, 'target')
  }

  /** 当前是否按住指针（node:moving 里用来决定是否刷新直线辅助浮层） */
  function isPointerDown() {
    return pointerDown
  }

  /** 正在被拖动端点的后端折点导线（edge:change:* 里判定是否该解除钉住） */
  function getDraggingPinnedEdge() {
    return draggingPinnedEdge
  }

  return {
    HARNESS_ANCHOR_NAME,
    registerHarnessAttachAnchor,
    setupHarnessAttachTracking,
    syncEdgeEndTools,
    releasePinnedVertices,
    releaseNodePinnedVertices,
    isPointerDown,
    getDraggingPinnedEdge,
  }
}
