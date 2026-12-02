/**
 * 拖拽期「导线是否走直线」辅助：判据与几何计算。
 *
 * <p>背景：零拐点导线要求两端**端口锚点共线**。端口锚点 = 节点位置 + 端口在节点边上的
 * 均分位置（取决于节点宽高与同侧端口数），所以「事后平移节点去凑对齐」很难操作 ——
 * 拖拽过程中的实时反馈正是解药：未对齐时直接画出「当前锚点 → 理想对齐位置」的间隙线，
 * 以及对齐之后这条线会走的理想走线（只给线，不给读数或状态文字）。
 *
 * <p><b>为什么单独成文件</b>：`edge-router.ts` 的「几乎对齐即拉直」判据原先只存在于路由内部。
 * 拖拽辅助必须用**同一个**判据 —— 否则会出现「提示说已是直线、实际渲染出折点」（或反之）。
 * 把判据抽到这里，路由与辅助共同引用，口径只有一份。
 *
 * <p>本模块只做几何判断：不依赖 Vue、不读写 cell 数据（辅助线是纯交互浮层，绝不进保存 JSON）。
 */
/**
 * 视为「几乎对齐」的最大偏移（图坐标，约等于 px）。
 *
 * <p>与 `edge-router.ts` 的拉直容差是**同一个值**：辅助提示说「已是直线」时，
 * 路由必须真的会把它渲染成零拐点。改这里即同时作用于路由与拖拽辅助。
 */
export const STRAIGHTEN_TOLERANCE = 6

/** 图坐标点 */
export interface GuidePoint {
  x: number
  y: number
}

/** 锚点贴在节点的哪条边；`null` = 不在任何边上（自由点、导线上的 T 形分支点等） */
export type AnchorSide = 'top' | 'bottom' | 'left' | 'right' | null

/** 竖直侧（上/下边，端口竖着出入）；未知按竖直处理，与后端 `OrthogonalRouter` 一致 */
export function isVerticalSide(side: AnchorSide): boolean {
  return side !== 'left' && side !== 'right'
}

/** 判断「锚点贴着节点哪条边」的容差（px） */
const SIDE_EPS = 2

/** 锚点贴在矩形的哪条边上（取距离最近的一条，超出 {@link SIDE_EPS} 视为不在边上） */
export function sideOfAnchor(
  anchor: GuidePoint,
  rect: { x: number; y: number; width: number; height: number },
): AnchorSide {
  const candidates: Array<[Exclude<AnchorSide, null>, number]> = [
    ['left', Math.abs(anchor.x - rect.x)],
    ['right', Math.abs(anchor.x - (rect.x + rect.width))],
    ['top', Math.abs(anchor.y - rect.y)],
    ['bottom', Math.abs(anchor.y - (rect.y + rect.height))],
  ]
  let best: AnchorSide = null
  let bestValue = SIDE_EPS
  for (const [side, distance] of candidates) {
    if (distance <= bestValue) {
      best = side
      bestValue = distance
    }
  }
  return best
}

/** 直线性判定结果 */
export interface Straightness {
  /** 松手/保持当前位置时，这条线是否会渲染成**零拐点**（两点直连） */
  straight: boolean
  /** 这条线的自然走向：两端偏移更小、即「该对齐」的轴 */
  axis: 'vertical' | 'horizontal'
  /** 垂直于 {@link axis} 的偏移量（px）；0 = 完全共线 */
  offset: number
}

/**
 * 判断两端锚点是否会走直线。
 *
 * <p>与 `edge-router.ts` 的规则②**逐字等价**（含其隐含的完全对齐特例）：
 * <pre>
 * dx = |sx - tx|，dy = |sy - ty|
 * straight = (dx <= 6 && dy >= dx) || (dy <= 6 && dx >= dy)
 * </pre>
 * 路由侧原先写的是 `dx > 0 && dx <= 6 && dy >= dx`（`dx === 0` 时由内置 orth 也输出直线），
 * 这里把 `dx === 0` / `dy === 0` 显式纳入 —— 输出同样是两点直线，行为等价。
 */
export function straightnessOf(source: GuidePoint, target: GuidePoint): Straightness {
  const dx = Math.abs(source.x - target.x)
  const dy = Math.abs(source.y - target.y)
  const straight =
    (dx <= STRAIGHTEN_TOLERANCE && dy >= dx) || (dy <= STRAIGHTEN_TOLERANCE && dx >= dy)
  return {
    straight,
    axis: dy >= dx ? 'vertical' : 'horizontal',
    offset: Math.min(dx, dy),
  }
}

/**
 * **路由侧**判据：是否用「两端锚点的两点直线」替换内置 orth 的结果。
 *
 * <p>与 {@link straightnessOf} 唯一的差别在**完全共线**（dx = 0 或 dy = 0）这一种：
 * 那种情况下内置 orth 输出的本来就是一条直线，交给它处理即可 —— 若这里也返回两点锚点，
 * 首末点会落到**端口圆心**上（内置路径会按端口圆边界自动内缩），画布上线的端头会多出
 * 一小截、`routePoints` 也会多出两个冗余点（实测回归：`e_g3` 由 `M 1443.1 … L 1496.9`
 * 变成 4 点路径）。因此这里显式把完全共线排除，行为与重构前逐字一致。
 */
export function shouldStraightenByRouter(source: GuidePoint, target: GuidePoint): boolean {
  const dx = Math.abs(source.x - target.x)
  const dy = Math.abs(source.y - target.y)
  if (dx <= 0 || dy <= 0) return false
  return straightnessOf(source, target).straight
}

/**
 * 把 `anchor` 沿端口出入方向对齐到 `other` 后的**理想位置**：
 * 上/下边（或未识别边）的端口按列对齐（x 取 other.x），左/右边按行对齐（y 取 other.y）。
 */
export function idealAlignedPoint(
  anchor: GuidePoint,
  other: GuidePoint,
  side: AnchorSide,
): GuidePoint {
  return isVerticalSide(side)
    ? { x: other.x, y: anchor.y }
    : { x: anchor.x, y: other.y }
}

/** 端点的解析结果 */
interface ResolvedEnd {
  point: GuidePoint
  /** 该端所属节点是否在本次拖动集合里（在动 → 坐标必须实时算，不能用缓存锚点） */
  moved: boolean
  side: AnchorSide
}

/** 一条边两端锚点 + 哪一端在动 */
export interface EdgeAnchorInfo {
  source: GuidePoint
  target: GuidePoint
  movedEnd: 'source' | 'target' | 'both' | null
  sourceSide: AnchorSide
  targetSide: AnchorSide
}

function toPoint(value: any): GuidePoint | null {
  if (!value || typeof value !== 'object') return null
  const x = Number(value.x)
  const y = Number(value.y)
  return Number.isFinite(x) && Number.isFinite(y) ? { x, y } : null
}

function safeBBox(node: any): { x: number; y: number; width: number; height: number } | null {
  try {
    const bbox = node?.getBBox?.()
    const point = toPoint(bbox)
    if (!point) return null
    const width = Number(bbox.width)
    const height = Number(bbox.height)
    if (!Number.isFinite(width) || !Number.isFinite(height)) return null
    return { x: point.x, y: point.y, width, height }
  } catch {
    return null
  }
}

/** 端点声明的节点 id（自由点 / 无 cell 时返回 null） */
function terminalCellId(term: any): string | null {
  if (term == null) return null
  if (typeof term === 'string') return term
  const cell = term.cell
  return cell == null ? null : String(cell)
}

/**
 * 单次 {@link buildStraightGuides} 内的测量缓存。
 *
 * <p>拖拽是逐帧热路径，`node.getBBox()`（强制布局）与 `node.getPortsPosition(group)`
 * （按组重算端口均分）都是重活，而同一节点会被它的多条边在一帧内反复问到。
 * 缓存把「每帧每节点一次」落到实处。
 */
interface BuildCache {
  /** node → bbox（含 null：测过但取不到，避免重复 try） */
  bbox: Map<any, { x: number; y: number; width: number; height: number } | null>
  /** node → portId → 图坐标锚点（一次算整个端口组，同组其它端口直接复用） */
  anchors: Map<any, Map<string, GuidePoint | null>>
}

/** 带缓存的 bbox 测量（一帧内同一节点只测一次） */
function cachedBBox(cache: BuildCache, node: any) {
  const hit = cache.bbox.get(node)
  if (hit !== undefined) return hit
  const value = safeBBox(node)
  cache.bbox.set(node, value)
  return value
}

/**
 * 带缓存的实时端口锚点。
 *
 * <p>与 {@link nodePortAnchor} 同口径，但把 `getPortsPosition(group)` 的整组结果
 * 按节点缓存：hub 类节点（单节点 20+ 端口）每帧只需为每个 group 算一次均分。
 */
function cachedPortAnchor(cache: BuildCache, node: any, portId: string): GuidePoint | null {
  let byPort = cache.anchors.get(node)
  if (byPort?.has(portId)) return byPort.get(portId)!
  if (!byPort) {
    byPort = new Map()
    cache.anchors.set(node, byPort)
  }
  const group = node?.getPort?.(portId)?.group ?? null
  const layout = (node?.getPortsPosition?.(group) ?? {}) as Record<string, any>
  const origin = toPoint(node?.getPosition?.()) ?? { x: 0, y: 0 }
  for (const [pid, entry] of Object.entries(layout)) {
    if (byPort.has(pid)) continue
    const pos = toPoint(entry?.position)
    byPort.set(pid, pos ? { x: origin.x + pos.x, y: origin.y + pos.y } : null)
  }
  return byPort.get(portId) ?? null
}

/** 端点声明的端口 id（自由点 / 节点中心连接时返回 null） */
function terminalPortId(term: any): string | null {
  if (term == null || typeof term === 'string') return null
  const port = term.port
  return port == null ? null : String(port)
}

/**
 * 取某个端口的**实时**图坐标锚点。
 *
 * <p>用 X6 自己的端口布局结果（`node.getPortsPosition`）而不是自己复刻均分公式：
 * 「上/下/左/右边均分」与「百分比绝对定位」两类布局都由 X6 解析，复刻一份必然漂移。
 * 该 API 返回的是**相对节点原点**的坐标，加上节点位置即图坐标。
 */
export function nodePortAnchor(node: any, portId: string): GuidePoint | null {
  try {
    const group = node?.getPort?.(portId)?.group ?? null
    const layout = node?.getPortsPosition?.(group)
    const position = toPoint(layout?.[portId]?.position)
    if (!position) return null
    const origin = toPoint(node?.getPosition?.()) ?? { x: 0, y: 0 }
    return { x: origin.x + position.x, y: origin.y + position.y }
  } catch {
    return null
  }
}

/** 节点中心（未指定端口时 X6 的默认锚点） */
function nodeCenterAnchor(node: any): GuidePoint | null {
  const bbox = safeBBox(node)
  return bbox ? { x: bbox.x + bbox.width / 2, y: bbox.y + bbox.height / 2 } : null
}

/**
 * 解析边的一端锚点。
 *
 * <p>优先级：端点在**拖动集合内**的节点+端口 → 实时算（节点在动，缓存锚点是旧的）；
 * 其余（不动的节点、导线上的 T 形分支点、自由点）→ 用边视图的缓存锚点
 * （`EdgeView.sourceAnchor/targetAnchor`，该端没动，值精确）。
 *
 * <p>**性能约定（2026-10-14 CDP 实测驱动）**：bbox 测量（`node.getBBox()` 会强制
 * 布局）只对**在动的一端**做。非动端的 `side` 一律返回 `null` —— 辅助几何只消费
 * 拖动端的朝向（决定「按列对齐还是按行对齐」），而非动端测 bbox 正是大图拖动卡顿的
 * 主因（每帧对全图每个节点端都测一次，实测占拖动期 2.4% 自耗时且伴随强制布局）。
 */
function resolveEnd(
  graph: any,
  edge: any,
  which: 'source' | 'target',
  movingNodeIds: Set<string>,
  view: any,
  cache: BuildCache,
): ResolvedEnd | null {
  const term = which === 'source' ? edge.getSource?.() : edge.getTarget?.()
  const cellId = terminalCellId(term)
  const portId = terminalPortId(term)
  const node = cellId ? graph?.getCellById?.(cellId) : null
  const isNode = Number.isFinite(Number(node?.isNode?.())) ? Boolean(node?.isNode?.()) : false
  const moving = cellId != null && movingNodeIds.has(String(cellId))

  if (isNode) {
    if (moving) {
      // 在动的一端：bbox 与端口锚点都必须实时算（节点坐标每帧在变，缓存锚点是旧的）
      const bbox = cachedBBox(cache, node)
      const live = portId
        ? cachedPortAnchor(cache, node, portId)
        : bbox
          ? { x: bbox.x + bbox.width / 2, y: bbox.y + bbox.height / 2 }
          : null
      if (live) return { point: live, moved: true, side: bbox ? sideOfAnchor(live, bbox) : null }
    }
    const cached = toPoint(which === 'source' ? view?.sourceAnchor : view?.targetAnchor)
    if (cached) {
      // 不在动：视图缓存锚点即当前落点；side 无消费者，见函数文档的「性能约定」
      return { point: cached, moved: moving, side: null }
    }
    const fallback = portId ? cachedPortAnchor(cache, node, portId) : nodeCenterAnchor(node)
    if (!fallback) return null
    return { point: fallback, moved: moving, side: null }
  }

  // 导线上的 T 形分支 / 自由点：缓存锚点即当前落点
  const cached = toPoint(which === 'source' ? view?.sourceAnchor : view?.targetAnchor)
  return cached ? { point: cached, moved: false, side: null } : null
}

/**
 * 解析一条边两端的锚点；两端都不在拖动集合里时返回 `null`（这条边与本次拖动无关）。
 *
 * @param cache 单帧测量缓存（同帧多条边共享同一节点时避免重复测量）；缺省自建。
 */
export function edgeAnchors(
  graph: any,
  edge: any,
  movingNodeIds: Set<string>,
  cache?: BuildCache,
): EdgeAnchorInfo | null {
  if (!edge || typeof edge.getSource !== 'function') return null
  let view: any = null
  try {
    view = graph?.findViewByCell?.(edge) ?? null
  } catch {
    view = null
  }
  const own: BuildCache = cache ?? { bbox: new Map(), anchors: new Map() }
  const source = resolveEnd(graph, edge, 'source', movingNodeIds, view, own)
  const target = resolveEnd(graph, edge, 'target', movingNodeIds, view, own)
  if (!source || !target) return null
  if (!source.moved && !target.moved) return null
  return {
    source: source.point,
    target: target.point,
    movedEnd: source.moved && target.moved ? 'both' : source.moved ? 'source' : 'target',
    sourceSide: source.side,
    targetSide: target.side,
  }
}

/** 一条待绘制的辅助（图坐标；转屏幕坐标由调用方按 `localToClient` 处理） */
export interface StraightGuideItem {
  edgeId: string
  /** 松手后是否零拐点 */
  straight: boolean
  axis: 'vertical' | 'horizontal'
  /** 垂直该轴的偏移量（px） */
  offset: number
  /** 拖动端锚点 */
  from: GuidePoint
  /** 拖动端对齐到另一端后的理想位置（已直时与 {@link from} 相同） */
  gapTo: GuidePoint
  /** 另一端锚点（不动的那端） */
  to: GuidePoint
  /** 拖动端所在边，决定理想对齐点落在哪个方向（上/下边按列对齐、左/右边按行对齐） */
  side: AnchorSide
}

/**
 * 收集本次拖动的直线辅助项。
 *
 * <p>**两遍扫描（2026-10-14 CDP 实测驱动）**：第一遍只读端点 cell id（零 DOM 测量），
 * 收集与拖动集合相连的边；第二遍才做锚点解析。大图（500+ 边）下「每帧逐边做
 * findViewByCell + getBBox」是拖动卡顿的主因 —— 而绝大多数边与本次拖动无关，
 * 连端点都不用解析。实测把 hub（24 线）拖动的每帧边处理量从 524 降到 ~29。
 *
 * @param graph         画布实例
 * @param movingNodeIds 正在被拖动的节点 id（多选拖动时是全部）
 * @param isDualSub     判定「双色线副边」的谓词：副边与主边完全重叠，跳过以免出现双份浮层
 */
export function buildStraightGuides(
  graph: any,
  movingNodeIds: Set<string>,
  isDualSub: (edge: any) => boolean,
): StraightGuideItem[] {
  if (!graph || !movingNodeIds.size) return []
  let edges: any[] = []
  try {
    edges = graph.getEdges?.() ?? []
  } catch {
    return []
  }
  // 第一遍：只读端点声明的 cell id，筛出与拖动集合相连的边（自由点端返回 null，天然跳过）
  const touching: any[] = []
  for (const edge of edges) {
    const s = terminalCellId(edge.getSource?.())
    const t = terminalCellId(edge.getTarget?.())
    if ((s != null && movingNodeIds.has(s)) || (t != null && movingNodeIds.has(t))) {
      touching.push(edge)
    }
  }
  if (!touching.length) return []
  // 第二遍：只对相连边做锚点解析，测量按帧缓存
  const cache: BuildCache = { bbox: new Map(), anchors: new Map() }
  const items: StraightGuideItem[] = []
  for (const edge of touching) {
    if (isDualSub(edge)) continue
    const info = edgeAnchors(graph, edge, movingNodeIds, cache)
    if (!info) continue
    const state = straightnessOf(info.source, info.target)
    // 两端都在动时，取 source 端作为「拖动端」展示（两边对称，取哪端都一样）
    const fromSource = info.movedEnd !== 'target'
    const from = fromSource ? info.source : info.target
    const to = fromSource ? info.target : info.source
    const side = fromSource ? info.sourceSide : info.targetSide
    items.push({
      edgeId: String(edge.id),
      straight: state.straight,
      axis: state.axis,
      offset: state.offset,
      from,
      gapTo: idealAlignedPoint(from, to, side),
      to,
      side,
    })
  }
  return items
}
