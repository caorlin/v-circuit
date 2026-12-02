package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitConflict;
import com.forcartech.common.core.split.model.SplitContainerConflict;
import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitGroupDraft;
import com.forcartech.common.core.split.model.SplitNode;
import com.forcartech.common.core.split.model.SplitPlan;
import com.forcartech.model.dto.circuit.diagram.SplitPlanRequest;
import com.forcartech.model.enums.SplitBasisEnum;
import com.forcartech.model.enums.SplitStrategyEnum;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * L1 计划器 · 关键词 + 回路追踪（strategy = {@code KEYWORD}，服务 I1/I4/I5、P0-12）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description
 * <ul>
 *   <li>规则清洗：关键词 trim + 去重，空词规则丢弃；</li>
 *   <li>种子收集：命中元件剔除电源/搭铁（不可当种子），插件端子可当种子；</li>
 *   <li>归属裁决：完全等于 &gt; 包含 &gt; 关键词更长 &gt; 规则顺序靠前（可复现）；</li>
 *   <li>多源 BFS 追踪：<b>纳入不穿越</b>（I5），追到边界即纳入、不再穿过；</li>
 *   <li>残差组：trace=true 时未被任何组追到的元件汇成「其余元件」。</li>
 * </ul>
 * 本层<b>只产出分组</b>，不含任何坐标/几何。
 */
@Slf4j
public final class CircuitTracePlanner implements SplitPlanner {

    @Override
    public SplitStrategyEnum strategy() {
        return SplitStrategyEnum.KEYWORD;
    }

    @Override
    public SplitPlan plan(SplitGraph graph, SplitPlanRequest request) {
        SplitGraphSource source = graph.source();
        SplitBoundary boundary = graph.boundary();
        int totalNodes = totalNodes(graph);
        boolean trace = request == null || request.getTrace() == null || Boolean.TRUE.equals(request.getTrace());

        // 1) 规则清洗：无剩余规则 → 空计划①
        List<SplitKeywordArbiter.Rule> cleaned =
                SplitKeywordArbiter.cleanRules(request == null ? null : request.getRules());
        if (cleaned.isEmpty()) {
            return new SplitPlan(List.of(), List.of(), List.of(), totalNodes, List.of());
        }

        // 2) 命中收集（同时记 unmatchedKeywords）：与 FUNCTION 同源（M4 抽出，防裁决口径漂移）
        SplitKeywordArbiter.MatchResult match = SplitKeywordArbiter.collect(graph, cleaned);

        // 一个都没命中 → 空计划②
        if (match.nodeHits().isEmpty()) {
            return new SplitPlan(List.of(), List.of(), match.unmatchedKeywords(), totalNodes, List.of());
        }

        // 3) 归属裁决
        SplitKeywordArbiter.Arbitration arbitration = SplitKeywordArbiter.arbitrate(graph, match);
        LinkedHashMap<String, String> ownerKeyByNode = arbitration.ownerKeyByNode();
        List<SplitConflict> conflicts = arbitration.conflicts();
        List<String> unmatched = match.unmatchedKeywords();

        // 4) 每组追踪
        List<SplitGroupDraft> groups = new ArrayList<>();
        LinkedHashMap<String, String> groupNames = new LinkedHashMap<>();
        LinkedHashMap<String, List<String>> groupMembers = new LinkedHashMap<>();
        Set<String> allGroupedNodes = new LinkedHashSet<>();
        for (SplitKeywordArbiter.Rule rule : cleaned) {
            LinkedHashSet<String> seeds = new LinkedHashSet<>();
            String ownerKey = "rule:" + rule.index();
            LinkedHashMap<String, List<String>> keywordHits = match.keywordHitsByRule().get(rule.index());
            for (String keyword : rule.keywords()) {
                for (String nodeId : keywordHits.getOrDefault(keyword, List.of())) {
                    if (ownerKey.equals(ownerKeyByNode.get(nodeId))) {
                        seeds.add(nodeId);
                    }
                }
            }
            if (seeds.isEmpty()) {
                continue;
            }
            String key = "rule:" + rule.index();
            SplitGroupDraft draft = buildTraceGroup(graph, boundary, key, rule.name(),
                    seeds, trace, match.matchedKeywordsByRule().getOrDefault(rule.index(), List.of()));
            groups.add(draft);
            groupNames.put(key, rule.name());
            groupMembers.put(key, draft.nodeIds());
            allGroupedNodes.addAll(draft.nodeIds());
        }

        // 5) 残差组
        if (trace) {
            LinkedHashSet<String> residual = new LinkedHashSet<>();
            for (String nodeId : graph.nodeIds()) {
                if (allGroupedNodes.contains(nodeId) || graph.containerIndex().isContainer(nodeId)) {
                    continue;
                }
                SplitBoundary.BoundaryKind kind = boundary.kindOf(nodeId);
                if (kind == SplitBoundary.BoundaryKind.POWER || kind == SplitBoundary.BoundaryKind.GROUND) {
                    continue;
                }
                residual.add(nodeId);
            }
            if (!residual.isEmpty()) {
                String key = "keyword:residual";
                String name = "其余元件";
                groups.add(new SplitGroupDraft(key, name, SplitBasisEnum.RESIDUAL.getText(),
                        new ArrayList<>(residual), edgesTouching(source, residual),
                        List.of(), List.of(), List.of(), false, List.of()));
                groupNames.put(key, name);
                groupMembers.put(key, new ArrayList<>(residual));
            }
        }

        // 6) 容器冲突（按本层分组顺序）
        List<SplitContainerConflict> containerConflicts =
                graph.containerIndex().conflictsFor(groupNames, groupMembers);

        log.info("KEYWORD 规划完成,规则数={},分组数={},冲突数={},未命中关键词={}",
                cleaned.size(), groups.size(), conflicts.size(), unmatched.size());
        return new SplitPlan(groups, conflicts, unmatched, totalNodes, containerConflicts);
    }

    // ------------------------------------------------------------------ 追踪

    private SplitGroupDraft buildTraceGroup(SplitGraph graph, SplitBoundary boundary, String key, String name,
                                            LinkedHashSet<String> seeds, boolean trace, List<String> matchedKeywords) {
        SplitGraphSource source = graph.source();
        LinkedHashSet<String> nodeIds = new LinkedHashSet<>();
        List<String> through = new ArrayList<>();
        List<String> stopAt = new ArrayList<>();
        boolean reachedPower = false;
        boolean reachedGround = false;

        if (trace) {
            Deque<String> queue = new ArrayDeque<>(seeds);
            while (!queue.isEmpty()) {
                String nodeId = queue.poll();
                if (nodeIds.contains(nodeId)) {
                    continue;
                }
                nodeIds.add(nodeId);
                SplitBoundary.BoundaryKind kind = boundary.kindOf(nodeId);
                if (kind != SplitBoundary.BoundaryKind.NONE) {
                    // 纳入不穿越（I5）：边界纳入但不再展开；插件端子不进 stopAtLabels
                    if (kind == SplitBoundary.BoundaryKind.POWER) {
                        reachedPower = true;
                        if (stopAt.size() < 3) {
                            stopAt.add("电源框 " + displayLabel(source, nodeId));
                        }
                    } else if (kind == SplitBoundary.BoundaryKind.GROUND) {
                        reachedGround = true;
                        if (stopAt.size() < 3) {
                            stopAt.add("搭铁 " + displayLabel(source, nodeId));
                        }
                    }
                    continue;
                }
                if (!seeds.contains(nodeId) && through.size() < 2) {
                    through.add(displayLabel(source, nodeId));
                }
                for (String neighbour : graph.adjacency().getOrDefault(nodeId, Set.of())) {
                    if (!nodeIds.contains(neighbour)) {
                        queue.add(neighbour);
                    }
                }
            }
        } else {
            nodeIds.addAll(seeds);
        }

        List<String> seedLabels = firstN(displayLabels(source, seeds), 3);
        List<String> edgeIds = edgesTouching(source, nodeIds);
        boolean openEnded = trace && !reachedPower && !reachedGround;
        return new SplitGroupDraft(key, name, SplitBasisEnum.KEYWORD.getText(),
                new ArrayList<>(nodeIds), edgeIds, seedLabels, through, stopAt, openEnded, matchedKeywords);
    }

    // ------------------------------------------------------------------ 工具

    /**
     * {@code totalNodes}：参与分组的元件总数，不计容器盒。
     */
    static int totalNodes(SplitGraph graph) {
        return graph.nodeIds().size() - graph.containerIndex().containerIds().size();
    }

    /**
     * 与给定节点集合相接的边（一端在集合内即命中）；保源顺序。
     */
    static List<String> edgesTouching(SplitGraphSource source, Collection<String> nodeIds) {
        Set<String> set = new LinkedHashSet<>(nodeIds);
        List<String> edgeIds = new ArrayList<>();
        for (SplitEdge edge : source.edges()) {
            if (set.contains(edge.sourceCell()) || set.contains(edge.targetCell())) {
                edgeIds.add(edge.id());
            }
        }
        return edgeIds;
    }

    private static String displayLabel(SplitGraphSource source, String nodeId) {
        SplitNode node = source.node(nodeId);
        return node == null ? (nodeId == null ? "" : nodeId) : node.displayLabel();
    }

    private static List<String> displayLabels(SplitGraphSource source, Collection<String> nodeIds) {
        List<String> labels = new ArrayList<>();
        for (String nodeId : nodeIds) {
            labels.add(displayLabel(source, nodeId));
        }
        return labels;
    }

    private static List<String> firstN(List<String> list, int n) {
        return list.size() <= n ? new ArrayList<>(list) : new ArrayList<>(list.subList(0, n));
    }

    // 命中收集 / 归属裁决已抽到 SplitKeywordArbiter（M4），FUNCTION 策略复用同一口径。
}
