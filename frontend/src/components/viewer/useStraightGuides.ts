/**
 * 拖拽期「导线是否走直线」辅助的状态与几何换算。
 *
 * <p>从 `CircuitDiagramViewer.vue` 拆出（2026-10-14，行为不变）。背景：零拐点导线要求
 * 两端**端口锚点共线**，而锚点 = 节点位置 + 端口在节点边上的均分位置（取决于节点宽高与
 * 同侧端口数）—— 靠肉眼判断很难。这里**只画辅助线**：未对齐时给「间隙线 + 理想走线」，
 * 对齐时不给任何浮层（看不到辅助线就代表已经共线）。刻意不显示偏移读数与「直线/否」的状态标签。
 *
 * <p>判据与路由共用 `utils/straight-guide.ts#straightnessOf`（口径只有一份）：提示「直线」时，
 * 松手后渲染出来必定没有折点。浮层是纯交互产物，不写 cell 数据、不进保存 JSON、不导出。
 *
 * <p>`graph` 以 getter 注入（viewer 里的 graph 是惰性创建的单例），`isDualSub` 由调用方
 * 提供（双色线副边判定住在 viewer 的双色线域，避免反向依赖）。
 */
import { computed, ref } from 'vue'
import type { Graph } from '@antv/x6'
import { buildStraightGuides, type StraightGuideItem } from '@/utils/straight-guide'

export function useStraightGuides(
  getGraph: () => Graph | null,
  isDualSub: (edge: any) => boolean,
) {
  /** 图坐标下的辅助项（屏幕坐标在 straightGuides 里换算） */
  const straightGuideItems = ref<StraightGuideItem[]>([])

  interface StraightGuideScreen {
    edgeId: string
    from: { x: number; y: number }
    gapTo: { x: number; y: number }
    to: { x: number; y: number }
  }

  /**
   * 辅助项 → 画布容器内 px。
   * 只输出**未对齐**的那些：已对齐时整层为空，页面上不会留下任何浮层。
   */
  const straightGuides = computed<StraightGuideScreen[]>(() => {
    const items = straightGuideItems.value
    const graph = getGraph()
    if (!graph || !items.length) return []
    const container = graph.container
    if (!container) return []
    const box = container.getBoundingClientRect()
    const toScreen = (point: { x: number; y: number }) => {
      const client = graph.localToClient(point.x, point.y)
      return { x: client.x - box.left, y: client.y - box.top }
    }
    const rows: StraightGuideScreen[] = []
    for (const item of items) {
      if (item.straight) continue
      rows.push({
        edgeId: item.edgeId,
        from: toScreen(item.from),
        gapTo: toScreen(item.gapTo),
        to: toScreen(item.to),
      })
    }
    return rows
  })

  /**
   * 本次拖拽中**实际观察到在动**的节点（由 node:moving 累积，松手清空）。
   *
   * ⚠️ 不能用 `getSelectedCells()` 推断拖动集合：实测（CDP 真机）选中 `term1` 后按下并拖动
   * `comp1`，X6 只移动 comp1 而**选中集合仍是 `['term1']`** —— 按选中集合算会把没动的节点
   * 也当成在动，给出的辅助线就与事实不符。按事件累积则只会包含真的动过的节点。
   */
  const draggingNodeIds = new Set<string>()

  /** 拖动中逐帧重算（node:moving 的派发频率 = mousemove） */
  function updateStraightGuides(node?: any) {
    const graph = getGraph()
    if (!graph || node?.id == null) {
      straightGuideItems.value = []
      return
    }
    draggingNodeIds.add(String(node.id))
    const items = buildStraightGuides(graph, draggingNodeIds, isDualSub)
    // 空 → 空不碰响应式：多选拖动时大量边与拖动无关，避免每帧一轮无意义 patch
    if (!items.length && !straightGuideItems.value.length) return
    straightGuideItems.value = items
  }

  /** 松手 / 画布变换 / 相关 cell 变化时收起浮层 */
  function clearStraightGuides() {
    draggingNodeIds.clear()
    if (straightGuideItems.value.length) straightGuideItems.value = []
  }

  return { straightGuides, updateStraightGuides, clearStraightGuides }
}
