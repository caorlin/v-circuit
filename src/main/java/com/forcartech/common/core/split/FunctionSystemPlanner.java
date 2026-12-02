package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitContainerConflict;
import com.forcartech.common.core.split.model.SplitGroupDraft;
import com.forcartech.common.core.split.model.SplitNode;
import com.forcartech.common.core.split.model.SplitPlan;
import com.forcartech.model.dto.circuit.diagram.SplitPlanRequest;
import com.forcartech.model.enums.SplitBasisEnum;
import com.forcartech.model.enums.SplitStrategyEnum;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * L1 计划器 · 功能系统（strategy = {@code FUNCTION}，M4，服务 I4/I10/I14–I16）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 按「功能系统」而非「回路拓扑」分组：香氛系统一张图、手机无线充一张图。
 * <p><b>输入与 KEYWORD 同构</b>（{@code rules: [{name, keywords}]}）—— 用户手动填系统名 + 关键词，
 * 或由 AI 推荐后回填；<b>不新增任何词典表</b>，归属信号全部来自本次请求。
 * <p>与 KEYWORD 的唯一差别是<b>追踪口径</b>：
 * <ul>
 *   <li><b>I14 公共节点纳入不穿透</b>：电源 / 搭铁 / 插件端子 / 绞接点 / 保险丝盒被多个系统共用，
 *       若沿电气连通无脑扩散，各系统会互相穿透成同一片（真实主图实测四组两两重叠 7~12 个）。
 *       这里遇到公共节点就<b>收进来、但不再往外扩</b>；</li>
 *   <li><b>I15 异系统阻断</b>：已被别组认领的元件不再纳入，组间 nodeIds 交集恒为空；</li>
 *   <li><b>I16 零丢失</b>：既没被任何系统认领、也不是公共节点的元件汇进「其余元件」残差组。</li>
 * </ul>
 * 命中与归属裁决复用 {@link SplitKeywordArbiter}（与 KEYWORD 同源，防口径漂移）。
 * <p>本层<b>只产出分组</b>，不含任何坐标 / 几何。
 */
@Slf4j
public final class FunctionSystemPlanner implements SplitPlanner {

    /** 残差组 key */
    private static final String RESIDUAL_KEY = "function:residual";
    /** 残差组名 */
    private static final String RESIDUAL_NAME = "其余元件";
    /** {@code seedLabels} 上限 */
    private static final int SEED_LABEL_MAX = 3;
    /** {@code throughLabels} 上限 */
    private static final int THROUGH_LABEL_MAX = 2;
    /** {@code stopAtLabels} 上限 */
    private static final int STOP_LABEL_MAX = 3;

    @Override
    public SplitStrategyEnum strategy() {
        return SplitStrategyEnum.FUNCTION;
    }

    @Override
    public SplitPlan plan(SplitGraph graph, SplitPlanRequest request) {
        SplitGraphSource source = graph.source();
        SplitBoundary boundary = graph.boundary();
        SplitPublicNodes publicNodes = SplitPublicNodes.of(graph);
        int totalNodes = CircuitTracePlanner.totalNodes(graph);

        // 1) 规则清洗 → 空计划①
        List<SplitKeywordArbiter.Rule> cleaned =
                SplitKeywordArbiter.cleanRules(request == null ? null : request.getRules());
        if (cleaned.isEmpty()) {
            return new SplitPlan(List.of(), List.of(), List.of(), totalNodes, List.of());
        }

        // 2) 命中收集 → 空计划②
        SplitKeywordArbiter.MatchResult match = SplitKeywordArbiter.collect(graph, cleaned);
        if (match.nodeHits().isEmpty()) {
            return new SplitPlan(List.of(), List.of(), match.unmatchedKeywords(), totalNodes, List.of());
        }

        // 3) 归属裁决（与 KEYWORD 同源）
        SplitKeywordArbiter.Arbitration arbitration = SplitKeywordArbiter.arbitrate(graph, match);
        Map<String, String> ownerKeyByNode = arbitration.ownerKeyByNode();

        // 4) 每组受控追踪
        List<SplitGroupDraft> groups = new ArrayList<>();
        LinkedHashMap<String, String> groupNames = new LinkedHashMap<>();
        LinkedHashMap<String, List<String>> groupMembers = new LinkedHashMap<>();
        Set<String> allGroupedNodes = new LinkedHashSet<>();
        for (SplitKeywordArbiter.Rule rule : cleaned) {
            String ownerKey = "rule:" + rule.index();
            LinkedHashSet<String> seeds = new LinkedHashSet<>();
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
            ControlledTrace trace = controlledTrace(graph, boundary, publicNodes, ownerKeyByNode, seeds);
            String key = "rule:" + rule.index();
            SplitGroupDraft draft = new SplitGroupDraft(key, rule.name(), SplitBasisEnum.FUNCTION.getText(),
                    new ArrayList<>(trace.nodeIds()),
                    CircuitTracePlanner.edgesTouching(source, trace.nodeIds()),
                    firstN(displayLabels(source, seeds), SEED_LABEL_MAX),
                    firstN(trace.throughLabels(), THROUGH_LABEL_MAX),
                    firstN(trace.stopAtLabels(), STOP_LABEL_MAX),
                    trace.openEnded(),
                    match.matchedKeywordsByRule().getOrDefault(rule.index(), List.of()));
            groups.add(draft);
            groupNames.put(key, rule.name());
            groupMembers.put(key, draft.nodeIds());
            allGroupedNodes.addAll(draft.nodeIds());
        }

        // 5) 残差组（I16）：没进任何系统、也不是公共节点的元件（公共节点只作副本，不单独成组）
        List<String> residual = new ArrayList<>();
        for (String nodeId : graph.nodeIds()) {
            if (allGroupedNodes.contains(nodeId) || publicNodes.isPublic(nodeId)) {
                continue;
            }
            residual.add(nodeId);
        }
        if (!residual.isEmpty()) {
            groups.add(new SplitGroupDraft(RESIDUAL_KEY, RESIDUAL_NAME, SplitBasisEnum.RESIDUAL.getText(),
                    residual, CircuitTracePlanner.edgesTouching(source, residual),
                    List.of(), List.of(), List.of(), false, List.of()));
            groupNames.put(RESIDUAL_KEY, RESIDUAL_NAME);
            groupMembers.put(RESIDUAL_KEY, residual);
        }

        List<SplitContainerConflict> containerConflicts =
                graph.containerIndex().conflictsFor(groupNames, groupMembers);

        log.info("FUNCTION 规划完成,规则数={},分组数={},冲突数={},未命中关键词={}",
                cleaned.size(), groups.size(), arbitration.conflicts().size(), match.unmatchedKeywords().size());
        return new SplitPlan(groups, arbitration.conflicts(), match.unmatchedKeywords(), totalNodes,
                containerConflicts);
    }

    // ------------------------------------------------------------------ 受控追踪

    /**
     * 受控追踪结果。
     *
     * @param nodeIds       纳入的元件（含作为副本带进来的公共节点）
     * @param throughLabels 沿途带出的非公共元件展示名
     * @param stopAtLabels  追到的电源 / 搭铁标签
     * @param openEnded     既没追到电源也没追到搭铁
     */
    private record ControlledTrace(Set<String> nodeIds, List<String> throughLabels,
                                   List<String> stopAtLabels, boolean openEnded) {
    }

    /**
     * 受控追踪（I14/I15）：公共节点纳入不穿透；别组已认领的节点既不纳入也不穿透。
     */
    private static ControlledTrace controlledTrace(SplitGraph graph, SplitBoundary boundary,
                                                   SplitPublicNodes publicNodes,
                                                   Map<String, String> ownerKeyByNode,
                                                   LinkedHashSet<String> seeds) {
        String selfKey = null;
        for (String seed : seeds) {
            selfKey = ownerKeyByNode.get(seed);
            if (selfKey != null) {
                break;
            }
        }
        SplitGraphSource source = graph.source();
        LinkedHashSet<String> nodeIds = new LinkedHashSet<>();
        List<String> through = new ArrayList<>();
        LinkedHashSet<String> stopAt = new LinkedHashSet<>();
        boolean reachedPower = false;
        boolean reachedGround = false;

        Deque<String> queue = new ArrayDeque<>(seeds);
        while (!queue.isEmpty()) {
            String nodeId = queue.poll();
            if (!nodeIds.add(nodeId)) {
                continue;
            }
            // I15：别组已认领 → 撤销并入、不再扩散
            String owner = ownerKeyByNode.get(nodeId);
            if (owner != null && selfKey != null && !selfKey.equals(owner)) {
                nodeIds.remove(nodeId);
                continue;
            }
            SplitBoundary.BoundaryKind kind = boundary.kindOf(nodeId);
            if (kind == SplitBoundary.BoundaryKind.POWER) {
                reachedPower = true;
                stopAt.add("电源框 " + displayLabel(source, nodeId));
                continue; // I5：边界纳入不穿透
            }
            if (kind == SplitBoundary.BoundaryKind.GROUND) {
                reachedGround = true;
                stopAt.add("搭铁 " + displayLabel(source, nodeId));
                continue;
            }
            // I14：公共节点（插件端子 / 绞接点 / 保险丝盒）纳入但不穿透
            if (publicNodes.isPublic(nodeId)) {
                // I17：例外 —— 公共节点<b>相邻的电源 / 搭铁</b>仍要带进来，否则子图看不出供电来源；
                // 只取这两类（不再扩散），不会因此把别的系统串进来
                for (String nb : graph.adjacency().getOrDefault(nodeId, Set.of())) {
                    if (nodeIds.contains(nb)) {
                        continue;
                    }
                    SplitBoundary.BoundaryKind nbKind = boundary.kindOf(nb);
                    if (nbKind == SplitBoundary.BoundaryKind.POWER) {
                        nodeIds.add(nb);
                        reachedPower = true;
                        stopAt.add("电源框 " + displayLabel(source, nb));
                    } else if (nbKind == SplitBoundary.BoundaryKind.GROUND) {
                        nodeIds.add(nb);
                        reachedGround = true;
                        stopAt.add("搭铁 " + displayLabel(source, nb));
                    }
                }
                continue;
            }
            if (!seeds.contains(nodeId)) {
                through.add(displayLabel(source, nodeId));
            }
            for (String neighbour : graph.adjacency().getOrDefault(nodeId, Set.of())) {
                if (nodeIds.contains(neighbour)) {
                    continue;
                }
                String nbOwner = ownerKeyByNode.get(neighbour);
                if (nbOwner != null && selfKey != null && !selfKey.equals(nbOwner)) {
                    continue; // I15：异系统阻断
                }
                queue.add(neighbour);
            }
        }
        boolean openEnded = !reachedPower && !reachedGround;
        return new ControlledTrace(nodeIds, through, new ArrayList<>(stopAt), openEnded);
    }

    // ------------------------------------------------------------------ 工具

    private static String displayLabel(SplitGraphSource source, String nodeId) {
        SplitNode node = source.node(nodeId);
        return node == null ? (nodeId == null ? "" : nodeId) : node.displayLabel();
    }

    private static List<String> displayLabels(SplitGraphSource source, Iterable<String> nodeIds) {
        List<String> labels = new ArrayList<>();
        for (String nodeId : nodeIds) {
            labels.add(displayLabel(source, nodeId));
        }
        return labels;
    }

    private static List<String> firstN(List<String> list, int n) {
        return list.size() <= n ? new ArrayList<>(list) : new ArrayList<>(list.subList(0, n));
    }
}
