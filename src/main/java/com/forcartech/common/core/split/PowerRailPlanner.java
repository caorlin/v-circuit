package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitConflict;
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
 * L1 计划器 · 供电轨（strategy = {@code POWER_RAIL}，服务 I1/I10/I13、R1–R6）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description
 * <ul>
 *   <li><b>轨接入点</b>（R1）：两支来源（电源节点端口行号 / 供电束锚点挂接）统一为 {@link SplitRailSupport.RailAttach}；</li>
 *   <li><b>单元投票</b>（R5）：接入点归属「负载端所在单元」，每单元取票数最多者为主线；
 *       平手依次比较「票数降序 → row 升序 → sourceId 字典序」（可复现）；</li>
 *   <li><b>轨前缀聚合</b>（R2）：前缀相同合成一轨（{@code rail:<前缀>}），不匹配模式单独成轨；</li>
 *   <li><b>组名口径</b>（R3）：{@code <前缀> 路（<labels>）}，<b>不写死中文映射表</b>；</li>
 *   <li><b>无轨单元</b>：搭铁回路 {@code rail:ground} / 真孤立点 {@code connected:orphans} / 兜底 {@code connected:*}；</li>
 *   <li><b>降级</b>（R4）：既无电源图元又无轨接入点 → 按 {@code connected} 语义分组，{@code degraded=true}，
 *       <b>不报空、不抛错</b>。</li>
 * </ul>
 * 本层<b>只产出分组，零 DB</b>（只吃中立模型）。
 */
@Slf4j
public final class PowerRailPlanner implements SplitPlanner {

    /** 供应来源串上限 */
    private static final int STOP_AT_MAX = 3;

    @Override
    public SplitStrategyEnum strategy() {
        return SplitStrategyEnum.POWER_RAIL;
    }

    @Override
    public SplitPlan plan(SplitGraph graph, SplitPlanRequest request) {
        int totalNodes = CircuitTracePlanner.totalNodes(graph);
        SplitPowerIndex power = graph.powerIndex();
        SplitGraphSource source = graph.source();
        SplitBoundary boundary = graph.boundary();
        List<SplitRailSupport.RailAttach> attachments = SplitRailSupport.railAttachments(graph);

        // ① 降级（R4）：既无电源节点/电源框，也无任何轨接入点 → 按 connected 语义分组
        if (attachments.isEmpty() && power.powerNodeIds().isEmpty() && power.powerBoxIds().isEmpty()) {
            return RailDegrade.toConnected(graph, totalNodes, "无可用供电轨（无电源节点且无供电束）");
        }

        List<Set<String>> units = graph.circuitUnits();

        // ② 单元投票取主导轨（R5）
        LinkedHashMap<Integer, LinkedHashMap<String, Vote>> allVotes = new LinkedHashMap<>();
        LinkedHashMap<Integer, Vote> unitWinner = new LinkedHashMap<>();
        LinkedHashSet<String> presentLabels = new LinkedHashSet<>();
        List<Integer> conflictUnits = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            Set<String> unit = units.get(i);
            LinkedHashMap<String, Vote> votes = new LinkedHashMap<>();
            for (SplitRailSupport.RailAttach attach : attachments) {
                if (attach.loadNodeId() != null && unit.contains(attach.loadNodeId())) {
                    votes.computeIfAbsent(attachKey(attach), k -> new Vote(attach)).count++;
                }
            }
            if (votes.isEmpty()) {
                continue;
            }
            allVotes.put(i, votes);
            Vote winner = maxByVotesThenSmallerRow(votes);
            unitWinner.put(i, winner);
            presentLabels.add(winner.attach.label());
            if (distinctLabels(votes) >= 2) {
                conflictUnits.add(i);
            }
        }

        // ③ 轨聚合（R2）：前缀 → labels（组内升序、组间按前缀升序）
        LinkedHashMap<String, List<String>> railGroups = SplitRailSupport.groupRailLabels(presentLabels);

        // 多轨单元记 conflicts（R5）
        List<SplitConflict> conflicts = new ArrayList<>();
        for (int i : conflictUnits) {
            conflicts.add(buildConflict(source, units.get(i), allVotes.get(i), unitWinner.get(i), railGroups));
        }

        // 组容器
        LinkedHashMap<String, LinkedHashSet<String>> groupNodes = new LinkedHashMap<>();
        LinkedHashMap<String, String> groupNames = new LinkedHashMap<>();
        LinkedHashMap<String, String> groupBasis = new LinkedHashMap<>();
        LinkedHashMap<String, List<String>> supplyLabelsByKey = new LinkedHashMap<>();
        LinkedHashMap<String, List<String>> stopAtByKey = new LinkedHashMap<>();

        // ③→ 有轨单元归组
        for (int i = 0; i < units.size(); i++) {
            Vote winner = unitWinner.get(i);
            if (winner == null) {
                continue;
            }
            String prefix = SplitRailSupport.prefixKeyOf(winner.attach.label());
            String key = "rail:" + prefix;
            groupNodes.computeIfAbsent(key, k -> new LinkedHashSet<>()).addAll(units.get(i));
            groupNames.putIfAbsent(key, SplitRailSupport.railGroupName(prefix,
                    railGroups.getOrDefault(prefix, List.of())));
            groupBasis.putIfAbsent(key, SplitBasisEnum.POWER_RAIL.getText());
            supplyLabelsByKey.putIfAbsent(key, railGroups.getOrDefault(prefix, List.of()));
            List<String> stopAt = stopAtByKey.computeIfAbsent(key, k -> new ArrayList<>());
            String text = stopAtText(winner.attach);
            if (stopAt.size() < STOP_AT_MAX && !stopAt.contains(text)) {
                stopAt.add(text);
            }
        }

        // ④ 无轨单元：搭铁回路 / 真孤立点 / 兜底连通分量
        LinkedHashSet<String> groundNodes = new LinkedHashSet<>();
        for (String id : graph.nodeIds()) {
            if (boundary.kindOf(id) == SplitBoundary.BoundaryKind.GROUND) {
                groundNodes.add(id);
            }
        }
        LinkedHashSet<String> groundUnitNodes = new LinkedHashSet<>();
        LinkedHashSet<String> orphanNodes = new LinkedHashSet<>();
        List<Set<String>> fallbackUnits = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            if (unitWinner.containsKey(i)) {
                continue;
            }
            Set<String> unit = units.get(i);
            if (unit.size() == 1) {
                String only = unit.iterator().next();
                if (graph.adjacency().getOrDefault(only, Set.of()).isEmpty()) {
                    orphanNodes.add(only);
                    continue;
                }
            }
            if (touchesGround(unit, groundNodes, graph)) {
                groundUnitNodes.addAll(unit);
                continue;
            }
            fallbackUnits.add(unit);
        }

        if (!orphanNodes.isEmpty()) {
            String key = "connected:orphans";
            groupNodes.put(key, new LinkedHashSet<>(orphanNodes));
            groupNames.put(key, "未连接元件");
            groupBasis.put(key, SplitBasisEnum.CONNECTED.getText());
            supplyLabelsByKey.put(key, List.of());
        }
        if (!groundUnitNodes.isEmpty()) {
            String key = "rail:ground";
            groupNodes.put(key, new LinkedHashSet<>(groundUnitNodes));
            groupNames.put(key, "搭铁回路");
            groupBasis.put(key, SplitBasisEnum.POWER_RAIL.getText());
            supplyLabelsByKey.put(key, List.of());
        }
        // 两端都是边界的导线（电源直连搭铁）→ 独立导线（可能 nodeCount=0）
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
        int seq = 0;
        for (Set<String> unit : fallbackUnits) {
            seq++;
            String first = unit.iterator().next();
            String key = "connected:" + seq + ":" + first;
            groupNodes.put(key, new LinkedHashSet<>(unit));
            groupNames.put(key, "第" + seq + "部分");
            groupBasis.put(key, SplitBasisEnum.CONNECTED.getText());
            supplyLabelsByKey.put(key, List.of());
        }

        // ⑤ 装配 SplitGroupDraft
        List<SplitGroupDraft> groups = new ArrayList<>();
        LinkedHashMap<String, List<String>> groupMembers = new LinkedHashMap<>();
        for (Map.Entry<String, LinkedHashSet<String>> entry : groupNodes.entrySet()) {
            String key = entry.getKey();
            List<String> nodeIds = new ArrayList<>(entry.getValue());
            List<String> edgeIds = "connected:leftover".equals(key)
                    ? leftoverEdges
                    : CircuitTracePlanner.edgesTouching(source, nodeIds);
            groups.add(new SplitGroupDraft(key, groupNames.get(key), groupBasis.get(key),
                    nodeIds, edgeIds, List.of(), List.of(),
                    new ArrayList<>(stopAtByKey.getOrDefault(key, List.of())), false, List.of(),
                    new ArrayList<>(supplyLabelsByKey.getOrDefault(key, List.of()))));
            groupMembers.put(key, nodeIds);
        }

        List<SplitContainerConflict> containerConflicts =
                graph.containerIndex().conflictsFor(groupNames, groupMembers);

        log.info("POWER_RAIL 规划完成,轨接入点={},单元数={},分组数={},冲突数={},降级=false",
                attachments.size(), units.size(), groups.size(), conflicts.size());
        return new SplitPlan(groups, conflicts, List.of(), totalNodes, containerConflicts, false, null);
    }

    // ------------------------------------------------------------------ 冲突

    private SplitConflict buildConflict(SplitGraphSource source, Set<String> unit,
                                        Map<String, Vote> votes, Vote winner,
                                        Map<String, List<String>> railGroups) {
        String first = unit.iterator().next();
        List<SplitConflict.Hit> hits = new ArrayList<>();
        for (Vote vote : votes.values()) {
            hits.add(new SplitConflict.Hit(hitKeyword(vote.attach), vote.attach.row(), vote.attach.label()));
        }
        String prefix = SplitRailSupport.prefixKeyOf(winner.attach.label());
        String ownerKey = "rail:" + prefix;
        String ownerName = SplitRailSupport.railGroupName(prefix, railGroups.getOrDefault(prefix, List.of()));
        return new SplitConflict(first, "回路单元(" + SplitRailSupport.displayLabel(source, first) + ")",
                hits, ownerKey, ownerName);
    }

    /**
     * {@code conflicts.hits[].keyword} 形式（R5）：
     * 电源节点 {@code <节点id>#<端口>(<轨>)}；供电束 {@code <harnessId>#<行号>(<轨>)}。
     */
    private static String hitKeyword(SplitRailSupport.RailAttach attach) {
        if (SplitRailSupport.SourceKind.POWER_FEED.name().equals(attach.sourceKind())) {
            return attach.sourceId() + "#" + attach.row() + "(" + attach.label() + ")";
        }
        return attach.sourceId() + "#" + attach.portId() + "(" + attach.label() + ")";
    }

    /** 供应来源串（落 {@code stopAtLabels}，≤3，§4.5）。 */
    private static String stopAtText(SplitRailSupport.RailAttach attach) {
        if (SplitRailSupport.SourceKind.POWER_FEED.name().equals(attach.sourceKind())) {
            return "供电束 " + hitKeyword(attach);
        }
        return "电源节点 " + hitKeyword(attach);
    }

    // ------------------------------------------------------------------ 投票工具

    /** 投票键：来源种类 + 来源 id + 行号。 */
    private static String attachKey(SplitRailSupport.RailAttach attach) {
        return attach.sourceKind() + "|" + attach.sourceId() + "|" + attach.row();
    }

    /** 票数最多者胜出；平手依次取 row 小者、sourceId 字典序小者（可复现）。 */
    private static Vote maxByVotesThenSmallerRow(Map<String, Vote> votes) {
        Vote best = null;
        for (Vote vote : votes.values()) {
            if (best == null) {
                best = vote;
                continue;
            }
            if (vote.count != best.count) {
                if (vote.count > best.count) {
                    best = vote;
                }
                continue;
            }
            if (vote.attach.row() != best.attach.row()) {
                if (vote.attach.row() < best.attach.row()) {
                    best = vote;
                }
                continue;
            }
            String candidateId = vote.attach.sourceId();
            String bestId = best.attach.sourceId();
            if (candidateId != null && (bestId == null || candidateId.compareTo(bestId) < 0)) {
                best = vote;
            }
        }
        return best;
    }

    /** 同单元接到的不同轨 label 数。 */
    private static int distinctLabels(Map<String, Vote> votes) {
        LinkedHashSet<String> labels = new LinkedHashSet<>();
        for (Vote vote : votes.values()) {
            labels.add(vote.attach.label());
        }
        return labels.size();
    }

    private static boolean touchesGround(Set<String> unit, Set<String> groundNodes, SplitGraph graph) {
        for (String nodeId : unit) {
            for (String neighbour : graph.adjacency().getOrDefault(nodeId, Set.of())) {
                if (groundNodes.contains(neighbour)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isPowerOrGround(SplitBoundary boundary, String nodeId) {
        SplitBoundary.BoundaryKind kind = boundary.kindOf(nodeId);
        return kind == SplitBoundary.BoundaryKind.POWER || kind == SplitBoundary.BoundaryKind.GROUND;
    }

    /** 一次投票（同一接入点的票数累加）。 */
    private static final class Vote {
        private final SplitRailSupport.RailAttach attach;
        private int count = 1;

        private Vote(SplitRailSupport.RailAttach attach) {
            this.attach = attach;
        }
    }
}
