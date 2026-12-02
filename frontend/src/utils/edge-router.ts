/**
 * 导线正交路由（以标准 `orth` 名覆盖 X6 内置实现）。
 *
 * 覆盖理由有两条，都是「内置 orth 的折点选得不对」：
 *
 * 1. **几乎对齐即拉直**：内置 orth 只要两端 x（或 y）相差 1~4px，就会在中间插一个极小的
 *    横向台阶；再经 rounded 连接器圆角处理后，看上去就是「导线没拉直、中间弯了一下」。
 *    这类偏差来自端口在节点边上均分、节点尺寸略有差异等渲染细节，不是真实走线意图。
 *
 * 2. **端口必须垂直出入节点**：内置 orth 的 `nodeToNode` → `freeJoin` 会**优先选
 *    `(target.x, source.y)`** 当折点。当下边端口 (px, nodeBottom) 连到右下方的目标时，
 *    折点就落在 y = 端口的 y = **节点下边线高度**上，于是导线顺着节点边框横着走 ——
 *    用户反馈的「线从绞接点引出来和节点边线重合」。正确做法是**垂直于端口所在边出线**
 *    （下边端口先向下走），与本仓库后端 `OrthogonalRouter` 的规则保持一致。
 *
 * 3. **插头端口的边靠「端口声明」判**：模块框的连接桩是 mini 插头，锚点在**插头头部**
 *    （离框边一个插头高，见 `modulePlugPorts.ts`）。判边原先只看锚点贴哪条边（2px 容差），
 *    这种锚点会被判成「不在边上」，第 2 条规则整体失效 → 导线从插头处先横向走
 *    （用户 2026-10-16：「从 circuit-element-plug 出发的导线，不能先向左或右走」）。
 *    修法：端点带端口时以**端口分组**定边，几何判定只作兜底。
 *
 * 4. **插头端沿轴向出入**：模块框相关导线改走 `manhattan`（避障，导线不穿节点内部，
 *    见 {@link routerForEdge}），但内置 manhattan 不管出入方向，会「贴着插头头部横着进」，
 *    故在其结果上做端部后处理（{@link reshapePlugEnd}）：把该端跑道平移到插头头部外侧
 *    一个插头高，再补一段轴向进出段。
 *
 * 四条都只在「没有人工折点」时生效；带折点的导线（后端确定性布局下发的正交通道、
 * 或用户手工拉过的走线）一律原样返回，绝不覆盖。
 */
import { Graph, routerRegistry } from '@antv/x6'
import { MODULE_PLUG_HEIGHT, isModulePlugShape } from '@/components/nodes/modulePlugPorts'
import {
  STRAIGHTEN_TOLERANCE,
  isVerticalSide,
  shouldStraightenByRouter,
  sideOfAnchor,
  type AnchorSide,
  type GuidePoint as RoutePoint,
} from '@/utils/straight-guide'

// 判据与端口几何已收敛到 `utils/straight-guide.ts`（拖拽辅助要用同一口径），
// 这里原样再导出，保持本模块既有的导出面不破坏。
export { STRAIGHTEN_TOLERANCE, isVerticalSide, sideOfAnchor } from '@/utils/straight-guide'
export type { AnchorSide, GuidePoint as RoutePoint } from '@/utils/straight-guide'

/** 覆盖的内置路由名：保持标准名称，保存出去的 JSON 仍为 `router: { name: 'orth' }` */
const ORTH_ROUTER = 'orth'

/** 折线通道吸附步长（与画布 grid.size 一致） */
const GRID_STEP = 8

/** 用于判断「段是横是竖 / 是否退化」的坐标容差（px） */
const TOL = 0.5

/** 两端同高/同列时，先离开节点的通道让位量（px） */
const CHANNEL_CLEARANCE = 24

/**
 * 检查完整折线（含两端锚点）的某一端是否「贴着自己的边横走」。
 *
 * @param polyline `[source, ...折点, target]`
 * @param atStart  true 检查首段（源端），false 检查末段（目标端）
 * @param side     该端锚点所在的边
 */
export function pinchesNodeEdge(
  polyline: RoutePoint[],
  atStart: boolean,
  side: AnchorSide,
): boolean {
  if (!side || polyline.length < 2) return false
  const a = (atStart ? polyline[0] : polyline[polyline.length - 1])!
  const b = (atStart ? polyline[1] : polyline[polyline.length - 2])!
  const dx = Math.abs(a.x - b.x)
  const dy = Math.abs(a.y - b.y)
  if (dx <= TOL && dy <= TOL) return false // 退化段
  const horizontal = dy <= TOL && dx > TOL
  const vertical = dx <= TOL && dy > TOL
  // 上/下边的端口必须竖着出线；左/右边的端口必须横着出线
  return isVerticalSide(side) ? horizontal : vertical
}

/**
 * 按「垂直出入端口」重排折点（规则与后端 `OrthogonalRouter.route` 一致）：
 * 两端都在竖直侧 → Z 形；都在水平侧 → 横 Z 形；一竖一横 → 直角 L（竖侧先出线）。
 */
export function planPerpendicularRoute(
  source: RoutePoint,
  target: RoutePoint,
  sourceSide: AnchorSide,
  targetSide: AnchorSide,
): RoutePoint[] {
  const sourceVertical = isVerticalSide(sourceSide)
  const targetVertical = isVerticalSide(targetSide)
  if (sourceVertical && targetVertical) {
    let midY = snap((source.y + target.y) / 2)
    if (Math.abs(source.y - target.y) <= TOL) {
      // 两端同高：仍要竖着出线，让通道先离开源节点（下边端口向下、上边端口向上）
      midY = sourceSide === 'top' ? source.y - CHANNEL_CLEARANCE : source.y + CHANNEL_CLEARANCE
    }
    return [
      { x: source.x, y: midY },
      { x: target.x, y: midY },
    ]
  }
  if (!sourceVertical && !targetVertical) {
    let midX = snap((source.x + target.x) / 2)
    if (Math.abs(source.x - target.x) <= TOL) {
      midX = sourceSide === 'left' ? source.x - CHANNEL_CLEARANCE : source.x + CHANNEL_CLEARANCE
    }
    return [
      { x: midX, y: source.y },
      { x: midX, y: target.y },
    ]
  }
  // 一竖一横：竖侧先出线，再水平进入横侧
  if (sourceVertical) {
    return [{ x: source.x, y: target.y }]
  }
  return [{ x: target.x, y: source.y }]
}

function snap(value: number): number {
  return Math.round(value / GRID_STEP) * GRID_STEP
}

/** 取某一端锚点贴在节点哪条边上（源/目标不是「节点 + 端口」时返回 null）。 */
function anchorSideOf(edgeView: any, which: 'source' | 'target'): AnchorSide {
  const edge = edgeView?.cell
  const anchor = which === 'source' ? edgeView?.sourceAnchor : edgeView?.targetAnchor
  if (!edge || !anchor) return null
  const term = which === 'source' ? edge.getSource?.() : edge.getTarget?.()
  const cellId = term && typeof term === 'object' ? term.cell : null
  if (!cellId) return null
  const graph = edgeView.graph ?? edge.graph
  const node = graph?.getCellById?.(cellId)
  if (!node || typeof node.getBBox !== 'function') return null
  // ① 端口声明优先：mini 插头的锚点在插头头上（离框边一个插头高），几何判定只看 2px 内贴边的
  //    锚点，会把它判成「不在边上」而让「垂直出入」这条规则整体失效（导线于是先横着走）。
  const portId = term && typeof term === 'object' ? term.port : null
  const declared = portId ? sideOfPortGroup(node.getPort?.(portId)?.group) : null
  if (declared) return declared
  // ② 其余端点（无端口 / 分组不是方位名）仍按锚点贴哪条边几何判定
  return sideOfAnchor(anchor, node.getBBox())
}

/** 端口分组名 → 方位（top/bottom/left/right）；relayPort / harnessPort 这类专用分组返回 null */
function sideOfPortGroup(group: unknown): AnchorSide {
  return group === 'top' || group === 'bottom' || group === 'left' || group === 'right' ? group : null
}

/** 从端点声明取方位（{cell, port} → 该端口分组的方位；取不到返回 null） */
function sideOfEndpoint(graph: any, term: unknown): AnchorSide {
  if (!term || typeof term !== 'object') return null
  const cellId = (term as any).cell
  const portId = (term as any).port
  if (!cellId || !portId) return null
  const node = graph?.getCellById?.(cellId)
  return node ? sideOfPortGroup(node.getPort?.(portId)?.group) : null
}

/** 端点是模块框的 mini 插头端口（导线需避障 + 按端口方向出入） */
function isModulePlugEndpoint(graph: any, term: unknown): boolean {
  if (!term || typeof term !== 'object') return false
  const cellId = (term as any).cell
  const portId = (term as any).port
  if (!cellId || !portId) return false
  const node = graph?.getCellById?.(cellId)
  return !!node && isModulePlugShape(node.shape)
}

const ALL_DIRECTIONS = ['top', 'right', 'bottom', 'left'] as const

/**
 * 建边时选路由器：**任一端接在模块框 mini 插头端口上**时用内置 `manhattan`——
 * 它带障碍避让（节点 bbox 默认为障碍），导线因此不会穿进模块框内部
 * （用户 2026-10-16：「导线不要和节点内重合」）；同时按端口分组锁定出线/入线方向，
 * 与既有的「垂直出入 / 插头轴向」口径一致。其余导线维持 `orth`（三条既有规则原样生效）。
 */
export function routerForEdge(graph: any, source: unknown, target: unknown): Record<string, any> {
  if (!isModulePlugEndpoint(graph, source) && !isModulePlugEndpoint(graph, target)) {
    return { name: 'orth' }
  }
  const startSide = sideOfEndpoint(graph, source)
  const endSide = sideOfEndpoint(graph, target)
  return {
    name: 'manhattan',
    args: {
      // 搜索网格与画布网格一致，出线段的"垂直偏移"也落在格上
      step: GRID_STEP,
      startDirections: startSide ? [startSide] : [...ALL_DIRECTIONS],
      endDirections: endSide ? [endSide] : [...ALL_DIRECTIONS],
    },
  }
}

/** 端点是否模块框 mini 插头端口 + 其方位（一次取全，供 manhattan 后处理用） */
function modulePlugSide(graph: any, term: unknown): AnchorSide {
  return isModulePlugEndpoint(graph, term) ? sideOfEndpoint(graph, term) : null
}

/**
 * manhattan 输出的**插头端后处理**：X6 的 manhattan 只保证「不穿障碍」，
 * 不保证插头端沿轴向出入 —— 实测会「贴着插头头部横着进来」。这里把该端的进出跑道平移到
 * 插头头部外侧一个插头高的位置，再补一段轴向进出段，与 orth 侧的「垂直出入」口径一致。
 *
 * @param route 路由返回的中间折点（不含两端锚点）
 * @param atStart true 处理源端（首个折点），false 处理目标端（末个折点）
 */
function reshapePlugEnd(
  route: RoutePoint[],
  anchor: RoutePoint,
  side: AnchorSide,
  atStart: boolean,
): RoutePoint[] {
  if (!side || route.length === 0) return route
  const vertical = isVerticalSide(side)
  const outward = side === 'top' || side === 'left' ? -1 : 1
  const exit: RoutePoint = vertical
    ? { x: anchor.x, y: anchor.y + outward * MODULE_PLUG_HEIGHT }
    : { x: anchor.x + outward * MODULE_PLUG_HEIGHT, y: anchor.y }
  const isAnchor = (p: RoutePoint) => Math.abs(p.x - anchor.x) <= TOL && Math.abs(p.y - anchor.y) <= TOL
  if (atStart) {
    // 跳过与锚点重合的退化点（内置路由会把锚点原样回带一个），看真正接锚的那段
    let i = 0
    while (i < route.length && isAnchor(route[i]!)) i += 1
    const next = route[i]
    if (!next) return route
    if (vertical ? Math.abs(next.x - anchor.x) <= TOL : Math.abs(next.y - anchor.y) <= TOL) {
      return route
    }
    const shifted: RoutePoint = vertical ? { x: next.x, y: exit.y } : { x: exit.x, y: next.y }
    return [exit, shifted, ...route.slice(i + 1)]
  }
  let j = route.length - 1
  while (j >= 0 && isAnchor(route[j]!)) j -= 1
  const prev = route[j]
  if (!prev) return route
  if (vertical ? Math.abs(prev.x - anchor.x) <= TOL : Math.abs(prev.y - anchor.y) <= TOL) {
    return route
  }
  const shifted: RoutePoint = vertical ? { x: prev.x, y: exit.y } : { x: exit.x, y: prev.y }
  return [...route.slice(0, j), shifted, exit]
}

let registered = false

/** 注册拉直路由（全局仅注册一次）：以标准 `orth` 名称覆盖内置实现 */
export function registerStraighteningRouter(): void {
  if (registered) {
    return
  }
  const orthRouter = routerRegistry.get(ORTH_ROUTER)
  if (!orthRouter) {
    return
  }

  Graph.registerRouter(
    ORTH_ROUTER,
    function (vertices: any[], options: any, edgeView: any) {
      // 内置路由的 this 类型为 EdgeView，显式绑定后再调用（实现本身只用第三个参数）
      const points = orthRouter.call(edgeView, vertices || [], options || {}, edgeView)
      // 有手工折点时保持原样，避免破坏用户自己拉的走线（含后端下发的正交通道）
      if (vertices && vertices.length) {
        return points
      }
      // 与内置 orth 路由取同一组端点（锚点），保证判断与路由结果一致
      const source = edgeView?.sourceAnchor
      const target = edgeView?.targetAnchor
      if (!source || !target) {
        return points
      }

      // ① 端口垂直出入：若内置结果让导线贴着自己的边横走，改为「先垂直于边出线」
      const sourceSide = anchorSideOf(edgeView, 'source')
      const targetSide = anchorSideOf(edgeView, 'target')
      const polyline: RoutePoint[] = [source, ...(points || []), target]
      if (
        pinchesNodeEdge(polyline, true, sourceSide) ||
        pinchesNodeEdge(polyline, false, targetSide)
      ) {
        return planPerpendicularRoute(source, target, sourceSide, targetSide)
      }

      // ② 几乎对齐即拉直（判据与拖拽辅助共用，口径只有一份；
      //    完全共线仍交给内置 orth —— 详见 shouldStraightenByRouter 的注释）
      if (shouldStraightenByRouter(source, target)) {
        return [
          { x: source.x, y: source.y },
          { x: target.x, y: target.y },
        ]
      }
      return points
    },
    true,
  )

  // manhattan（模块框相关导线用它避障，见 routerForEdge）同样要覆盖：内置实现不保证
  // 插头端沿轴向出入，这里在其结果上做端部后处理
  const manhattanRouter = routerRegistry.get('manhattan')
  if (manhattanRouter) {
    Graph.registerRouter(
      'manhattan',
      function (vertices: any[], options: any, edgeView: any) {
        const points = manhattanRouter.call(edgeView, vertices || [], options || {}, edgeView)
        // 有手工折点时保持原样（同 orth 覆盖的口径）
        if (vertices && vertices.length) {
          return points
        }
        const source = edgeView?.sourceAnchor
        const target = edgeView?.targetAnchor
        if (!source || !target) {
          return points
        }
        const graph = edgeView.graph ?? edgeView.cell?.graph
        const sourceSide = modulePlugSide(graph, edgeView.cell?.getSource?.())
        const targetSide = modulePlugSide(graph, edgeView.cell?.getTarget?.())
        // 「几乎对齐即拉直」也要在 manhattan 侧生效（用户 2026-10-16：绞接点上方的线头拉不直）。
        // 插头锚点按「同侧均分」算出来、天生不落格（与绞接点中心差约一格），所以插头端参与的边
        // 容差放宽到一格（GRID_STEP）；命中即直接直连，不再做轴向端部处理（与 orth 口径一致）。
        const dx = Math.abs(source.x - target.x)
        const dy = Math.abs(source.y - target.y)
        const plugAligned =
          (sourceSide || targetSide) &&
          ((dx <= GRID_STEP && dy > STRAIGHTEN_TOLERANCE) ||
            (dy <= GRID_STEP && dx > STRAIGHTEN_TOLERANCE))
        if (shouldStraightenByRouter(source, target) || plugAligned) {
          return [
            { x: source.x, y: source.y },
            { x: target.x, y: target.y },
          ]
        }
        let route: RoutePoint[] = points || []
        if (sourceSide) {
          route = reshapePlugEnd(route, source, sourceSide, true)
        }
        if (targetSide) {
          route = reshapePlugEnd(route, target, targetSide, false)
        }
        return route
      },
      true,
    )
  }
  registered = true
}
