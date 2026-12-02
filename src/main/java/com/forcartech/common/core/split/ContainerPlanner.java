package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitContainerConflict;
import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitGroupDraft;
import com.forcartech.common.core.split.model.SplitPlan;
import com.forcartech.model.dto.circuit.diagram.SplitPlanRequest;
import com.forcartech.model.enums.SplitBasisEnum;
import com.forcartech.model.enums.SplitStrategyEnum;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * L1 计划器 · 保险丝盒簇（strategy = {@code CONTAINER}，服务 I1/I8、R3）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description
 * <ul>
 *   <li><b>盒 → 下游单元</b>（I1）：盒内元件所在单元 + 从盒内元件出发的下游单元归盒；一个单元只归首个盒
 *       （{@code boxIds} 确定序，「盒优先」）；</li>
 *   <li><b>盒优先于电源域</b>（§3.2 step3）：域标签进该组 {@code supplyLabels}（组内前端可见），不另拆组；</li>
 *   <li><b>key</b> = {@code container:<盒id>}、{@code basis} = 「保险丝盒」；盒本身<b>不进 nodeIds</b>（I8）；</li>
 *   <li><b>空盒</b>（未圈进元件）由 {@link SplitContainerIndex} 判为非容器 → 按普通元件参与，<b>不丢</b>；</li>
 *   <li><b>无容器盒</b>（R4）→ 按 {@code connected} 语义分组，{@code degraded=true}；</li>
 *   <li>{@code containerConflicts} 复用 {@link SplitContainerIndex#conflictsFor}（盒被打散）。</li>
 * </ul>
 * 本层<b>只产出分组，零 DB</b>（只吃中立模型）。
 */
@Slf4j
public final class ContainerPlanner implements SplitPlanner {

    @Override
    public SplitStrategyEnum strategy() {
        return SplitStrategyEnum.CONTAINER;
    }

    @Override
    public SplitPlan plan(SplitGraph graph, SplitPlanRequest request) {
        int totalNodes = CircuitTracePlanner.totalNodes(graph);
        SplitGraphSource source = graph.source();
        SplitBoundary boundary = graph.boundary();
        SplitContainerIndex boxes = graph.containerIndex();
        Set<String> boxIds = boxes.containerIds();

        // ① 无容器盒 → 降级（R4）：按 connected 语义分组
        if (boxIds.isEmpty()) {
            return RailDegrade.toConnected(graph, totalNodes, "无保险丝盒容器（按线路连接关系分组）");
        }

        List<Set<String>> units = graph.circuitUnits();

        // ② 盒 → 下游单元（盒优先：先命中的盒先收，一个单元只归首个盒）
        LinkedHashMap<String, LinkedHashSet<Integer>> boxUnits = new LinkedHashMap<>();
        for (String boxId : boxIds) {
            boxUnits.put(boxId, new LinkedHashSet<>());
        }
        LinkedHashSet<Integer> assigned = new LinkedHashSet<>();
        for (int i = 0; i < units.size(); i++) {
            Set<String> unit = units.get(i);
            for (String boxId : boxIds) {
                boolean hit = false;
                for (String member : boxes.membersOf(boxId)) {
                    if (unit.contains(member)) {
                        hit = true;
                        break;
                    }
                }
                if (hit) {
                    boxUnits.get(boxId).add(i);
                    assigned.add(i);
                    break;
                }
            }
        }

        // ③ 每盒一组：nodeIds = 盒内元件 ∪ 其单元节点（不含容器盒自身 —— I8）
        List<SplitRailSupport.RailAttach> attachments = SplitRailSupport.railAttachments(graph);
        LinkedHashMap<String, LinkedHashSet<String>> groupNodes = new LinkedHashMap<>();
        LinkedHashMap<String, String> groupNames = new LinkedHashMap<>();
        LinkedHashMap<String, String> groupBasis = new LinkedHashMap<>();
        LinkedHashMap<String, List<String>> supplyLabelsByKey = new LinkedHashMap<>();
        for (String boxId : boxIds) {
            String key = "container:" + boxId;
            LinkedHashSet<String> nodes = new LinkedHashSet<>(boxes.membersOf(boxId));
            for (Integer idx : boxUnits.get(boxId)) {
                nodes.addAll(units.get(idx));
            }
            groupNodes.put(key, nodes);
            groupNames.put(key, SplitRailSupport.displayLabel(source, boxId));
            groupBasis.put(key, SplitBasisEnum.CONTAINER.getText());
            supplyLabelsByKey.put(key, railLabelsOf(attachments, nodes));
        }

        // ④ 未归属盒的单元 / 孤立点 → connected 语义组（同 SEMANTIC）；容器盒不进 nodeIds（I8）
        LinkedHashSet<String> orphanNodes = new LinkedHashSet<>();
        List<LinkedHashSet<String>> unassignedUnits = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            if (assigned.contains(i)) {
                continue;
            }
            LinkedHashSet<String> nodes = new LinkedHashSet<>(units.get(i));
            nodes.removeAll(boxIds);
            if (nodes.isEmpty()) {
                continue;
            }
            if (nodes.size() == 1) {
                String only = nodes.iterator().next();
                if (graph.adjacency().getOrDefault(only, Set.of()).isEmpty()) {
                    orphanNodes.add(only);
                    continue;
                }
            }
            unassignedUnits.add(nodes);
        }
        int seq = 0;
        for (LinkedHashSet<String> unit : unassignedUnits) {
            String neighbourKey = neighbourGroupKey(unit, graph, groupNodes);
            if (neighbourKey != null) {
                groupNodes.get(neighbourKey).addAll(unit);
            } else {
                seq++;
                String first = unit.iterator().next();
                String key = "connected:" + seq + ":" + first;
                groupNodes.put(key, unit);
                groupNames.put(key, "第" + seq + "部分");
                groupBasis.put(key, SplitBasisEnum.CONNECTED.getText());
                supplyLabelsByKey.put(key, List.of());
            }
        }
        if (!orphanNodes.isEmpty()) {
            String key = "connected:orphans";
            groupNodes.putIfAbsent(key, new LinkedHashSet<>(orphanNodes));
            groupNames.putIfAbsent(key, "未连接元件");
            groupBasis.putIfAbsent(key, SplitBasisEnum.CONNECTED.getText());
            supplyLabelsByKey.putIfAbsent(key, List.of());
        }
        // 两端都是边界的导线（电源直连搭铁）→ 独立导线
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
            supplyLabelsByKey.putIfAbsent(key, List.of());
        }

        // ⑤ 装配
        List<SplitGroupDraft> groups = new ArrayList<>();
        LinkedHashMap<String, List<String>> groupMembers = new LinkedHashMap<>();
        for (Map.Entry<String, LinkedHashSet<String>> entry : groupNodes.entrySet()) {
            String key = entry.getKey();
            List<String> nodeIds = new ArrayList<>(entry.getValue());
            List<String> edgeIds = "connected:leftover".equals(key)
                    ? leftoverEdges
                    : CircuitTracePlanner.edgesTouching(source, nodeIds);
            groups.add(new SplitGroupDraft(key, groupNames.get(key), groupBasis.get(key),
                    nodeIds, edgeIds, List.of(), List.of(), List.of(), false, List.of(),
                    new ArrayList<>(supplyLabelsByKey.getOrDefault(key, List.of()))));
            groupMembers.put(key, nodeIds);
        }

        List<SplitContainerConflict> containerConflicts =
                boxes.conflictsFor(groupNames, groupMembers);

        log.info("CONTAINER 规划完成,容器盒数={},单元数={},分组数={},容器冲突数={},降级=false",
                boxIds.size(), units.size(), groups.size(), containerConflicts.size());
        return new SplitPlan(groups, List.of(), List.of(), totalNodes, containerConflicts, false, null);
    }

    // ------------------------------------------------------------------ 工具

    /** 组内供电域标签（轨接入点中 {@code loadNodeId} 落在组内单元的 label，去重保序）。 */
    private static List<String> railLabelsOf(List<SplitRailSupport.RailAttach> attachments, Set<String> nodes) {
        LinkedHashSet<String> labels = new LinkedHashSet<>();
        for (SplitRailSupport.RailAttach attach : attachments) {
            if (attach.loadNodeId() != null && nodes.contains(attach.loadNodeId())) {
                labels.add(attach.label());
            }
        }
        return new ArrayList<>(labels);
    }

    /** 未归属单元按邻居投票靠拢已存在的组；无票返回 null。 */
    private static String neighbourGroupKey(Set<String> unit, SplitGraph graph,
                                            LinkedHashMap<String, LinkedHashSet<String>> groupNodes) {
        LinkedHashMap<String, Integer> votes = new LinkedHashMap<>();
        for (String nodeId : unit) {
            for (String neighbour : graph.adjacency().getOrDefault(nodeId, Set.of())) {
                if (unit.contains(neighbour)) {
                    continue;
                }
                String key = groupKeyOf(neighbour, groupNodes);
                if (key != null) {
                    votes.merge(key, 1, Integer::sum);
                }
            }
        }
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

    private static String groupKeyOf(String nodeId, LinkedHashMap<String, LinkedHashSet<String>> groupNodes) {
        for (Map.Entry<String, LinkedHashSet<String>> entry : groupNodes.entrySet()) {
            if (entry.getValue().contains(nodeId)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static boolean isPowerOrGround(SplitBoundary boundary, String nodeId) {
        SplitBoundary.BoundaryKind kind = boundary.kindOf(nodeId);
        return kind == SplitBoundary.BoundaryKind.POWER || kind == SplitBoundary.BoundaryKind.GROUND;
    }
}
