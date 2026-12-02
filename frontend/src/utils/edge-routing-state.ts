/** 后端折点按生成时的坐标固定。端点移动前先恢复自动路由，再清空旧折点。 */
export function releasePinnedRoute(edge: any, router: Record<string, any>): boolean {
  if (!edge || typeof edge.getVertices !== 'function') return false
  const vertices = edge.getVertices()
  if (!Array.isArray(vertices) || !vertices.length || edge.getRouter?.()?.name !== 'normal') {
    return false
  }
  // 先切换路由，避免清空折点后出现 normal 直接连接两个错位端点的中间状态。
  edge.setRouter(router)
  edge.setVertices([])
  return true
}

/** 只释放移动节点的关联边；普通自动路由和用户编辑的折点由各自路由继续维护。 */
export function releaseNodePinnedRoutes(
  graph: any,
  node: any,
  selectRouter: (source: unknown, target: unknown) => Record<string, any>,
): void {
  if (!graph || !node) return
  for (const edge of graph.getConnectedEdges(node) || []) {
    // 先判断是否仍被固定，后续 mousemove 不再反复修改已恢复的路由。
    if (edge.getRouter?.()?.name !== 'normal' || !edge.getVertices?.()?.length) continue
    releasePinnedRoute(edge, selectRouter(edge.getSource(), edge.getTarget()))
  }
}
