package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitEdge;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * L2 共享注入（服务 I6）：电源节点 + 供电束（虚拟电源）边。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 两类共享都是<b>按需</b>，都<b>不复制、不新建节点、不改连线归属</b>：
 * <ul>
 *   <li><b>电源节点</b>：本区确有导线接在该节点（或其端口）上才把节点 id 注入 {@code nodeIds}；</li>
 *   <li><b>供电束</b>（手画线束形态的虚拟电源）：本区只要有<b>任意一条边挂在束内任一根上</b>，
 *       就把它所在的<b>整束</b>边并入 {@code edgeIds}；<b>没有任何挂接的分区，一根都不进</b>。
 *       这与 {@link #inject} 完全同构 —— 有连线才注入，只是单位从「一个节点」变成「一整束边」。</li>
 * </ul>
 * 电源节点的 {@code data.labels} 与端口行原样保留（由切图侧节点 raw 原样复制保证）。
 * <p>搭铁不共享：追到才带出。
 */
public final class SplitSharedNodes {

    private SplitSharedNodes() {
    }

    /**
     * 共享节点 id 集合：电源节点 ∪ 电源框（保序）。
     */
    public static Set<String> sharedIds(SplitPowerIndex index, SplitBoundary boundary) {
        LinkedHashSet<String> shared = new LinkedHashSet<>();
        if (index == null) {
            return shared;
        }
        shared.addAll(index.powerNodeIds());
        shared.addAll(index.powerBoxIds());
        return shared;
    }

    /**
     * 共享<b>边</b> id 集合：供电束（虚拟电源）<b>整束按需</b>注入。
     *
     * <p>口径（2026-09-24 用户裁决）：本区只要有<b>任意一条边挂在束内任一根上</b>
     * （这条边本身是束内边，或它的端点 {@code cell} 指向束内某条边 —— {@code harnessAttachRatio}
     * 锚点挂接），就把该束<b>整束</b>边并入结果；<b>没有任何挂接的分区，一根都不进</b>。
     * 与 {@link #inject}（电源节点按需注入）完全同构。
     *
     * @param index       电源索引
     * @param partEdgeIds 本区<b>自有</b>边 id（节点相接 ∪ 前端显式传入，不含等电位闭包扩展出的宿主；
     *                    与 plan 侧 {@code draft.edgeIds()} 同源，保证 plan / apply 一致）
     * @param edgeById    边 id → 边
     * @return 本区应带上的供电束边（保束顺序 + 束内行序）；无挂接返回空集
     */
    public static Set<String> sharedEdgeIds(SplitPowerIndex index, Set<String> partEdgeIds,
                                            Map<String, SplitEdge> edgeById) {
        LinkedHashSet<String> shared = new LinkedHashSet<>();
        if (index == null) {
            return shared;
        }
        for (SplitPowerIndex.Feed feed : index.feeds()) {
            if (touchesFeed(feed, partEdgeIds, edgeById)) {
                shared.addAll(feed.edgeIds());
            }
        }
        return shared;
    }

    /**
     * 本区是否挂接了某束供电束：存在 {@code edge ∈ partEdgeIds}，使这条边本身是束内边，
     * 或它的端点 {@code cell} 指向束内某条边（锚点挂接）。
     *
     * <p>{@code partEdgeIds} 为空 / null，或 {@code edgeById} 里取不到边 → 视为未挂接。
     */
    private static boolean touchesFeed(SplitPowerIndex.Feed feed, Set<String> partEdgeIds,
                                       Map<String, SplitEdge> edgeById) {
        if (feed == null || partEdgeIds == null || partEdgeIds.isEmpty() || edgeById == null) {
            return false;
        }
        for (String edgeId : partEdgeIds) {
            SplitEdge edge = edgeById.get(edgeId);
            if (edge == null) {
                continue;
            }
            if (feed.edgeIds().contains(edgeId)) {
                return true;
            }
            if (feed.edgeIds().contains(edge.sourceCell()) || feed.edgeIds().contains(edge.targetCell())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 把共享节点 id 注入目标分区 {@code nodeIds}（去重、保序、不改连线归属）。
     *
     * <p><b>按需注入</b>（2026-09-23 用户反馈「没连电源的子图也挂着电源节点」）：
     * 只有该分区的导线确实接在这个节点（或它的端口）上时才注入 —— 判定看边端点的
     * {@code cell}，与端口 id 无关（用哪一行供电属于渲染层的事）。
     *
     * @param nodeIds     分区节点 id 列表（会被就地追加）
     * @param index       电源索引
     * @param graph       中立图（预留：后续策略可能按图裁剪）
     * @param partEdgeIds 该分区已归属的边 id（含等电位闭包与供电束共享边）
     * @param edgeById    边 id → 边
     */
    public static void inject(List<String> nodeIds, SplitPowerIndex index, SplitGraph graph,
                              Set<String> partEdgeIds, Map<String, SplitEdge> edgeById) {
        if (nodeIds == null || index == null) {
            return;
        }
        for (String id : sharedIds(index, graph == null ? null : graph.boundary())) {
            if (!touchesNode(partEdgeIds, edgeById, id)) {
                continue;
            }
            if (!nodeIds.contains(id)) {
                nodeIds.add(id);
            }
        }
    }

    /** 该分区的边里是否有端点落在这个节点上（接了才算用上这个电源）。 */
    private static boolean touchesNode(Set<String> partEdgeIds, Map<String, SplitEdge> edgeById, String nodeId) {
        if (partEdgeIds == null || partEdgeIds.isEmpty() || nodeId == null) {
            return false;
        }
        for (String edgeId : partEdgeIds) {
            SplitEdge edge = edgeById == null ? null : edgeById.get(edgeId);
            if (edge == null) {
                continue;
            }
            if (nodeId.equals(edge.sourceCell()) || nodeId.equals(edge.targetCell())) {
                return true;
            }
        }
        return false;
    }
}
