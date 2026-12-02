package com.forcartech.common.core.split;

import com.fasterxml.jackson.databind.JsonNode;
import com.forcartech.common.core.split.model.SplitContainerConflict;
import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitGroupDraft;
import com.forcartech.common.core.split.model.SplitNode;
import com.forcartech.common.core.split.model.SplitPlan;
import com.forcartech.model.dto.circuit.diagram.SplitPlanRequest;
import com.forcartech.model.enums.SplitBasisEnum;
import com.forcartech.model.enums.SplitSemanticKeyEnum;
import com.forcartech.model.enums.SplitStrategyEnum;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * L1 计划器 · 属性聚类（strategy = {@code SEMANTIC}，服务 I1、P0-14、防漂移 §4.11）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description
 * <ul>
 *   <li><b>回路为原子</b>（I1）：以 {@code circuitUnits()} 的回路单元为单位聚合，绝不切半；</li>
 *   <li><b>键优先级</b>：{@code harnessGroup} &gt; {@code module} &gt; {@code prefix} &gt; {@code connected}；
 *       {@code auto} 为降级链；</li>
 *   <li><b>退化</b>：无电源且无搭铁 → 按连线连通分量拆；</li>
 *   <li><b>靠拢</b>：未命中键的单元按「邻居投票」靠拢，否则单列；</li>
 *   <li>SEMANTIC 恒不产 conflicts / unmatchedKeywords；{@code openEnded} 恒 false。</li>
 * </ul>
 * 本层<b>只产出分组</b>，不含任何坐标/几何。
 */
@Slf4j
public final class SemanticClusterPlanner implements SplitPlanner {

    @Override
    public SplitStrategyEnum strategy() {
        return SplitStrategyEnum.SEMANTIC;
    }

    @Override
    public SplitPlan plan(SplitGraph graph, SplitPlanRequest request) {
        SplitGraphSource source = graph.source();
        SplitBoundary boundary = graph.boundary();
        int totalNodes = CircuitTracePlanner.totalNodes(graph);

        String rawStrategy = request == null ? null : request.getSemanticStrategy();
        boolean auto = rawStrategy == null || rawStrategy.isBlank()
                || "auto".equalsIgnoreCase(rawStrategy.trim());
        SplitSemanticKeyEnum forced = auto ? null : SplitSemanticKeyEnum.normalize(rawStrategy);

        boolean hasPower = !graph.powerIndex().powerNodeIds().isEmpty() || !graph.powerIndex().powerBoxIds().isEmpty();
        boolean hasGround = hasGround(boundary, graph.nodeIds());
        boolean degraded = !hasPower && !hasGround;

        // 真孤立点（无任何连线）单独抽出，不参与单元聚合
        LinkedHashSet<String> orphans = new LinkedHashSet<>();
        List<Set<String>> units = new ArrayList<>();
        for (Set<String> unit : graph.circuitUnits()) {
            if (unit.size() == 1) {
                String only = unit.iterator().next();
                if (graph.adjacency().getOrDefault(only, Set.of()).isEmpty()) {
                    orphans.add(only);
                    continue;
                }
            }
            units.add(unit);
        }

        LinkedHashMap<String, LinkedHashSet<String>> groupNodes = new LinkedHashMap<>();
        LinkedHashMap<String, String> groupNames = new LinkedHashMap<>();
        LinkedHashMap<String, String> groupBasis = new LinkedHashMap<>();
        LinkedHashMap<String, String> harnessNameByValue = new LinkedHashMap<>();
        int[] partSeq = {0};

        // pass 1：带键的单元直接归组；无键的留待邻居投票
        List<Set<String>> unassigned = new ArrayList<>();
        for (Set<String> unit : units) {
            if (degraded) {
                addConnectedGroup(groupNodes, groupNames, groupBasis, ++partSeq[0], unit);
                continue;
            }
            GroupKey key = resolveUnit(unit, graph, forced, auto, harnessNameByValue);
            if (key == null) {
                unassigned.add(unit);
                continue;
            }
            addGroup(groupNodes, groupNames, groupBasis, key, unit);
        }

        // pass 2：未命中键的单元按邻居投票靠拢，否则单列
        for (Set<String> unit : unassigned) {
            String neighbourKey = neighbourGroupKey(unit, graph, groupNodes);
            if (neighbourKey != null) {
                groupNodes.get(neighbourKey).addAll(unit);
            } else {
                addConnectedGroup(groupNodes, groupNames, groupBasis, ++partSeq[0], unit);
            }
        }

        // 真孤立点 → 单组「未连接元件」
        if (!orphans.isEmpty()) {
            addGroup(groupNodes, groupNames, groupBasis,
                    new GroupKey("connected:orphans", "未连接元件", SplitBasisEnum.CONNECTED.getText()), orphans);
        }

        // 两端都是边界（电源直连搭铁）的导线 → 「独立导线」（可能 nodeCount=0）
        List<String> leftoverEdges = new ArrayList<>();
        for (SplitEdge edge : source.edges()) {
            if (isPowerOrGround(boundary, edge.sourceCell()) && isPowerOrGround(boundary, edge.targetCell())) {
                leftoverEdges.add(edge.id());
            }
        }
        if (!leftoverEdges.isEmpty()) {
            String key = "connected:leftover";
            groupNodes.putIfAbsent(key, new LinkedHashSet<>());
            groupNames.putIfAbsent(key, "独立导线");
            groupBasis.putIfAbsent(key, SplitBasisEnum.CONNECTED.getText());
        }

        // 装配草案
        List<SplitGroupDraft> groups = new ArrayList<>();
        for (Map.Entry<String, LinkedHashSet<String>> entry : groupNodes.entrySet()) {
            String key = entry.getKey();
            List<String> nodeIds = new ArrayList<>(entry.getValue());
            List<String> edgeIds = "connected:leftover".equals(key)
                    ? leftoverEdges
                    : CircuitTracePlanner.edgesTouching(source, nodeIds);
            groups.add(new SplitGroupDraft(key, groupNames.get(key), groupBasis.get(key),
                    nodeIds, edgeIds, List.of(), List.of(), List.of(), false, List.of()));
        }

        List<SplitContainerConflict> containerConflicts =
                graph.containerIndex().conflictsFor(groupNames, castMembers(groupNodes));

        log.info("SEMANTIC 规划完成,单元数={},分组数={},孤立点={},独立导线={}",
                units.size(), groups.size(), orphans.size(), leftoverEdges.size());
        // SEMANTIC 恒不产 conflicts / unmatchedKeywords
        return new SplitPlan(groups, List.of(), List.of(), totalNodes, containerConflicts);
    }

    // ------------------------------------------------------------------ 单元归键

    private GroupKey resolveUnit(Set<String> unit, SplitGraph graph, SplitSemanticKeyEnum forced,
                                 boolean auto, Map<String, String> harnessNameByValue) {
        List<SplitSemanticKeyEnum> chain = auto
                ? List.of(SplitSemanticKeyEnum.HARNESS_GROUP, SplitSemanticKeyEnum.MODULE, SplitSemanticKeyEnum.PREFIX)
                : downgradeChain(forced);
        for (SplitSemanticKeyEnum dim : chain) {
            if (dim == SplitSemanticKeyEnum.CONNECTED) {
                break;
            }
            Map<String, Integer> votes = votesOf(dim, unit, graph);
            if (votes.isEmpty()) {
                continue;
            }
            String value = maxKey(votes);
            return keyFor(dim, value, harnessNameByValue);
        }
        return null;
    }

    private static List<SplitSemanticKeyEnum> downgradeChain(SplitSemanticKeyEnum forced) {
        if (forced == null) {
            return List.of(SplitSemanticKeyEnum.CONNECTED);
        }
        return switch (forced) {
            case HARNESS_GROUP -> List.of(SplitSemanticKeyEnum.HARNESS_GROUP, SplitSemanticKeyEnum.MODULE,
                    SplitSemanticKeyEnum.PREFIX, SplitSemanticKeyEnum.CONNECTED);
            case MODULE -> List.of(SplitSemanticKeyEnum.MODULE, SplitSemanticKeyEnum.PREFIX,
                    SplitSemanticKeyEnum.CONNECTED);
            case PREFIX -> List.of(SplitSemanticKeyEnum.PREFIX, SplitSemanticKeyEnum.CONNECTED);
            case CONNECTED -> List.of(SplitSemanticKeyEnum.CONNECTED);
        };
    }

    private GroupKey keyFor(SplitSemanticKeyEnum dim, String value, Map<String, String> harnessNameByValue) {
        return switch (dim) {
            case HARNESS_GROUP -> {
                String name = harnessNameByValue.computeIfAbsent(value,
                        k -> "线束" + (harnessNameByValue.size() + 1));
                yield new GroupKey("harness:" + value, name, SplitBasisEnum.HARNESS_GROUP.getText());
            }
            case MODULE -> new GroupKey("module:" + value, value, SplitBasisEnum.MODULE.getText());
            case PREFIX -> new GroupKey("prefix:" + value, value + " 元件", SplitBasisEnum.PREFIX.getText());
            case CONNECTED -> new GroupKey("connected:" + value, "第" + value + "部分",
                    SplitBasisEnum.CONNECTED.getText());
        };
    }

    /**
     * 单元在指定语义维度上的票数（值 → 票数，保首次出现序）。
     *
     * <p>取值优先级（R7，逐维一致）：<b>边 {@code data.<field>} &gt; {@code source.supplement()}
     * 对应表 &gt; 无（不投票）</b>。未调 {@code withSupplement} 时 supplement 为
     * {@link SplitSemanticSupplement#empty()} → 与 M1 逐字节一致。
     */
    private Map<String, Integer> votesOf(SplitSemanticKeyEnum dim, Set<String> unit, SplitGraph graph) {
        LinkedHashMap<String, Integer> votes = new LinkedHashMap<>();
        SplitGraphSource source = graph.source();
        if (dim == SplitSemanticKeyEnum.HARNESS_GROUP || dim == SplitSemanticKeyEnum.MODULE) {
            String field = dim == SplitSemanticKeyEnum.HARNESS_GROUP ? "harnessId" : "moduleCode";
            SplitSemanticSupplement supplement = source.supplement();
            for (SplitEdge edge : source.edges()) {
                if (!unit.contains(edge.sourceCell()) || !unit.contains(edge.targetCell())) {
                    continue;
                }
                String value = edgeDataText(edge, field);
                if (value == null || value.isBlank()) {
                    // 边 data 无值时退回补充表（L3 enrich 注入），仍无则跳过（不投票）
                    value = supplementValue(supplement, dim, edge.id());
                }
                if (value != null && !value.isBlank()) {
                    votes.merge(value, 1, Integer::sum);
                }
            }
        } else if (dim == SplitSemanticKeyEnum.PREFIX) {
            for (String nodeId : unit) {
                String prefix = prefixOf(source.node(nodeId));
                if (prefix != null && !prefix.isEmpty()) {
                    votes.merge(prefix, 1, Integer::sum);
                }
            }
        }
        return votes;
    }

    /**
     * 补充表取值（R7）：{@code HARNESS_GROUP → harnessNameOf}、{@code MODULE → moduleCodeOf}。
     */
    private static String supplementValue(SplitSemanticSupplement supplement, SplitSemanticKeyEnum dim, String edgeId) {
        if (supplement == null || supplement.isEmpty()) {
            return null;
        }
        return dim == SplitSemanticKeyEnum.HARNESS_GROUP
                ? supplement.harnessNameOf(edgeId)
                : supplement.moduleCodeOf(edgeId);
    }

    // ------------------------------------------------------------------ 靠拢

    private String neighbourGroupKey(Set<String> unit, SplitGraph graph,
                                     LinkedHashMap<String, LinkedHashSet<String>> groupNodes) {
        LinkedHashMap<String, Integer> votes = new LinkedHashMap<>();
        for (String nodeId : unit) {
            for (String neighbour : graph.adjacency().getOrDefault(nodeId, Set.of())) {
                if (unit.contains(neighbour)) {
                    continue;
                }
                String groupKey = groupKeyOf(neighbour, groupNodes);
                if (groupKey != null) {
                    votes.merge(groupKey, 1, Integer::sum);
                }
            }
        }
        return votes.isEmpty() ? null : maxKey(votes);
    }

    private static String groupKeyOf(String nodeId, LinkedHashMap<String, LinkedHashSet<String>> groupNodes) {
        for (Map.Entry<String, LinkedHashSet<String>> entry : groupNodes.entrySet()) {
            if (entry.getValue().contains(nodeId)) {
                return entry.getKey();
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 工具

    private void addConnectedGroup(LinkedHashMap<String, LinkedHashSet<String>> groupNodes,
                                   LinkedHashMap<String, String> groupNames,
                                   LinkedHashMap<String, String> groupBasis, int seq, Collection<String> members) {
        String first = members.isEmpty() ? "" : members.iterator().next();
        GroupKey key = new GroupKey("connected:" + seq + ":" + first, "第" + seq + "部分",
                SplitBasisEnum.CONNECTED.getText());
        addGroup(groupNodes, groupNames, groupBasis, key, members);
    }

    private void addGroup(LinkedHashMap<String, LinkedHashSet<String>> groupNodes,
                          LinkedHashMap<String, String> groupNames,
                          LinkedHashMap<String, String> groupBasis, GroupKey key, Collection<String> members) {
        groupNodes.computeIfAbsent(key.key(), k -> new LinkedHashSet<>()).addAll(members);
        groupNames.putIfAbsent(key.key(), key.name());
        groupBasis.putIfAbsent(key.key(), key.basis());
    }

    private static LinkedHashMap<String, List<String>> castMembers(
            LinkedHashMap<String, LinkedHashSet<String>> groupNodes) {
        LinkedHashMap<String, List<String>> result = new LinkedHashMap<>();
        for (Map.Entry<String, LinkedHashSet<String>> entry : groupNodes.entrySet()) {
            result.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        return result;
    }

    private static boolean hasGround(SplitBoundary boundary, List<String> nodeIds) {
        for (String nodeId : nodeIds) {
            if (boundary.kindOf(nodeId) == SplitBoundary.BoundaryKind.GROUND) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPowerOrGround(SplitBoundary boundary, String nodeId) {
        SplitBoundary.BoundaryKind kind = boundary.kindOf(nodeId);
        return kind == SplitBoundary.BoundaryKind.POWER || kind == SplitBoundary.BoundaryKind.GROUND;
    }

    /**
     * 取票数最多的键；平手取字典序最小者（确定性）。
     */
    private static String maxKey(Map<String, Integer> votes) {
        String best = null;
        int bestCount = -1;
        for (Map.Entry<String, Integer> entry : votes.entrySet()) {
            int count = entry.getValue();
            if (count > bestCount || (count == bestCount && (best == null || entry.getKey().compareTo(best) < 0))) {
                best = entry.getKey();
                bestCount = count;
            }
        }
        return best;
    }

    private static String edgeDataText(SplitEdge edge, String field) {
        JsonNode raw = edge.raw();
        JsonNode data = raw == null ? null : raw.get("data");
        if (data == null || !data.isObject()) {
            return null;
        }
        JsonNode value = data.get(field);
        return value != null && value.isValueNode() ? value.asText() : null;
    }

    /**
     * 元件编号前缀：连续字母（如 {@code D8040} → {@code D}）。
     */
    private static String prefixOf(SplitNode node) {
        if (node == null) {
            return null;
        }
        String text = node.componentNumber();
        if (text == null || text.isBlank()) {
            text = node.displayLabel();
        }
        if (text == null || text.isEmpty()) {
            return null;
        }
        int i = 0;
        while (i < text.length() && Character.isLetter(text.charAt(i))) {
            i++;
        }
        return i == 0 ? null : text.substring(0, i).toUpperCase(Locale.ROOT);
    }

    /**
     * 分组键（key/name/basis）。
     */
    private record GroupKey(String key, String name, String basis) {
    }
}
