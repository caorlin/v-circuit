package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitConflict;
import com.forcartech.common.core.split.model.SplitContainerConflict;
import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitGroupDraft;
import com.forcartech.common.core.split.model.SplitNode;
import com.forcartech.common.core.split.model.SplitPlan;
import com.forcartech.model.vo.circuit.SplitConflictVO;
import com.forcartech.model.vo.circuit.SplitContainerConflictVO;
import com.forcartech.model.vo.circuit.SplitGroupVO;
import com.forcartech.model.vo.circuit.SplitPlanVO;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 装配层：{@code SplitPlan}（中立模型）→ {@code SplitPlanVO}（前端契约）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 服务 §5.1 契约对齐、§5.2 key 速查、架构 §8 确定性：
 * <ul>
 *   <li><b>组排序</b>：{@code nodeCount} 降序、同数按 {@code key} 升序（确定性，I10）；</li>
 *   <li><b>组名去重</b>：重复自动加后缀 {@code (2)}/{@code (3)}（{@link #dedupName}）；</li>
 *   <li><b>crossEdgeCount</b>：一端在本组、另一端不在本组的边数；</li>
 *   <li><b>sampleComponents</b>≤5 / <b>sampleWires</b>≤3：按已定序取前 N 个；</li>
 *   <li><b>containerConflicts</b> 的 {@code groupKeys}/{@code groupNames} <b>顺序与最终 groups 一致</b>。</li>
 * </ul>
 * 采样与线号口径复用 {@link CircuitGraphCutter#wireNumberOf} 与 {@link SplitNode#displayLabel()}，
 * 不另立第二份实现。
 */
@Slf4j
public final class SplitPlanAssembler {

    /** 示例元件编号上限 */
    private static final int SAMPLE_COMPONENTS_MAX = 5;
    /** 示例线号上限 */
    private static final int SAMPLE_WIRES_MAX = 3;

    private SplitPlanAssembler() {
    }

    /**
     * 组装前端契约 VO。
     *
     * @param plan  计划器产出（可为 null，退化为空计划）
     * @param graph 中立图（取展示名/线号用；可为 null，此时采样退化为 id）
     * @return {@code SplitPlanVO}
     */
    public static SplitPlanVO toVo(SplitPlan plan, SplitGraph graph) {
        SplitPlanVO vo = new SplitPlanVO();
        if (plan == null) {
            vo.setGroups(new ArrayList<>());
            vo.setConflicts(new ArrayList<>());
            vo.setContainerConflicts(new ArrayList<>());
            vo.setUnmatchedKeywords(new ArrayList<>());
            vo.setTotalNodes(0);
            vo.setDroppedEdges(new ArrayList<>());
            vo.setDroppedEdgeCount(0);
            vo.setDegraded(false);
            vo.setDegradeReason(null);
            vo.setUnmatchedSeeds(new ArrayList<>());
            vo.setProvenance(null);
            return vo;
        }

        SplitGraphSource source = graph == null ? null : graph.source();
        Map<String, SplitEdge> edgeById = indexEdges(source);
        // 供电束（虚拟电源）是边级共享：按需注入，各组的边集合必须与 apply 侧（CircuitGraphCutter）一致
        SplitPowerIndex powerIndex = graph == null ? null : graph.powerIndex();

        // 1) 组草案 → VO（含 crossEdgeCount / sampleXxx 截断）
        List<SplitGroupVO> groups = new ArrayList<>();
        for (SplitGroupDraft draft : plan.groups()) {
            groups.add(toGroupVo(draft, source, edgeById, powerIndex));
        }

        // 2) 组排序：元件数降序、同数按 key 升序（确定性）
        groups.sort(Comparator.comparingInt(SplitGroupVO::getNodeCount).reversed()
                .thenComparing(SplitGroupVO::getKey));

        // 3) 组名去重加后缀（按最终顺序，保证确定性）
        LinkedHashSet<String> usedNames = new LinkedHashSet<>();
        for (SplitGroupVO group : groups) {
            group.setName(dedupName(group.getName(), usedNames));
        }

        // 4) 冲突
        List<SplitConflictVO> conflicts = new ArrayList<>();
        for (SplitConflict conflict : plan.conflicts()) {
            conflicts.add(toConflictVo(conflict));
        }

        // 5) 容器冲突：groupKeys/groupNames 重排为与最终 groups 一致
        LinkedHashMap<String, String> finalNameByKey = new LinkedHashMap<>();
        List<String> sortedKeys = new ArrayList<>();
        for (SplitGroupVO group : groups) {
            finalNameByKey.put(group.getKey(), group.getName());
            sortedKeys.add(group.getKey());
        }
        List<SplitContainerConflictVO> containerConflicts = new ArrayList<>();
        for (SplitContainerConflict conflict : plan.containerConflicts()) {
            containerConflicts.add(toContainerConflictVo(conflict, sortedKeys, finalNameByKey));
        }

        vo.setGroups(groups);
        vo.setConflicts(conflicts);
        vo.setContainerConflicts(containerConflicts);
        vo.setUnmatchedKeywords(plan.unmatchedKeywords() == null
                ? new ArrayList<>() : new ArrayList<>(plan.unmatchedKeywords()));
        vo.setTotalNodes(plan.totalNodes());

        // M2：降级信号（POWER_RAIL 无可用供电轨 / CONTAINER 无容器盒时置 true）
        vo.setDegraded(plan.degraded());
        vo.setDegradeReason(plan.degradeReason());

        // 6) 未归属导线：源图里有、但没有任何分区接走的边 —— 不再静默丢
        List<String> droppedEdges = droppedEdges(source, groups);
        vo.setDroppedEdges(droppedEdges);
        vo.setDroppedEdgeCount(droppedEdges.size());

        // M3：确定性路径 unmatchedSeeds 恒 []；provenance 恒定 null（AI 计划由 L3 另行填充）
        vo.setUnmatchedSeeds(new ArrayList<>());
        vo.setProvenance(null);

        if (!droppedEdges.isEmpty()) {
            log.warn("规划存在未归属导线,数量={},示例={}",
                    droppedEdges.size(), droppedEdges.subList(0, Math.min(5, droppedEdges.size())));
        }
        log.info("规划装配完成,分组数={},冲突数={},容器冲突数={},总元件数={},未归属导线数={}",
                groups.size(), conflicts.size(), containerConflicts.size(), vo.getTotalNodes(), droppedEdges.size());
        return vo;
    }

    /**
     * 未被任何分区接走的导线 id（保源顺序）。
     *
     * <p>有挂接的供电束已整束并入对应分区，不会出现在这里；真出现的说明「这条线两端都不属于任何分区」，
     * 拆分产物里会看不到它 —— 前端必须提示，不能让用户自己发现少东西。
     */
    private static List<String> droppedEdges(SplitGraphSource source, List<SplitGroupVO> groups) {
        List<String> dropped = new ArrayList<>();
        if (source == null) {
            return dropped;
        }
        Set<String> claimed = new LinkedHashSet<>();
        for (SplitGroupVO group : groups) {
            if (group.getEdgeIds() != null) {
                claimed.addAll(group.getEdgeIds());
            }
        }
        for (SplitEdge edge : source.edges()) {
            if (!claimed.contains(edge.id())) {
                dropped.add(edge.id());
            }
        }
        return dropped;
    }

    // ------------------------------------------------------------------ 单组

    private static SplitGroupVO toGroupVo(SplitGroupDraft draft, SplitGraphSource source,
                                          Map<String, SplitEdge> edgeById, SplitPowerIndex powerIndex) {
        SplitGroupVO vo = new SplitGroupVO();
        vo.setKey(draft.key());
        vo.setName(draft.name());
        vo.setBasis(draft.basis());

        // nodeIds 去重保序（电源共享会导致同一 id 出现两次）
        LinkedHashSet<String> nodeIds = new LinkedHashSet<>();
        if (draft.nodeIds() != null) {
            for (String id : draft.nodeIds()) {
                if (id != null) {
                    nodeIds.add(id);
                }
            }
        }
        List<String> nodeIdList = new ArrayList<>(nodeIds);
        vo.setNodeIds(nodeIdList);

        LinkedHashSet<String> edgeIdSet = new LinkedHashSet<>();
        if (draft.edgeIds() != null) {
            edgeIdSet.addAll(draft.edgeIds());
        }
        // 供电束整束按需：用本组自己的边集合（不含束）判定是否挂接，命中才并入整束
        edgeIdSet.addAll(SplitSharedNodes.sharedEdgeIds(powerIndex, new LinkedHashSet<>(edgeIdSet), edgeById));
        List<String> edgeIds = new ArrayList<>(edgeIdSet);
        vo.setEdgeIds(edgeIds);
        vo.setNodeCount(nodeIdList.size());
        vo.setEdgeCount(edgeIds.size());
        vo.setCrossEdgeCount(crossEdgeCount(edgeIds, nodeIds, edgeById, source));

        vo.setSeedLabels(copyOrEmpty(draft.seedLabels()));
        vo.setThroughLabels(copyOrEmpty(draft.throughLabels()));
        vo.setStopAtLabels(copyOrEmpty(draft.stopAtLabels()));
        vo.setOpenEnded(draft.openEnded());
        vo.setMatchedKeywords(copyOrEmpty(draft.matchedKeywords()));
        // M2：本组供电轨标签清单（只读；老 draft.supplyLabels 为 null 时取空列表）
        vo.setSupplyLabels(copyOrEmpty(draft.supplyLabels()));

        vo.setSampleComponents(sampleComponents(source, nodeIdList, SAMPLE_COMPONENTS_MAX));
        vo.setSampleWires(sampleWires(edgeById, edgeIds, SAMPLE_WIRES_MAX));
        return vo;
    }

    /**
     * 跨区线数：{@code edgeIds} 中「一端在本组、另一端在<b>别组真实节点</b>」的边数（异或）。
     *
     * <p>浮空端点（供电束的坐标端点）与「挂在另一条边上」的锚点端<b>不参与计数</b> ——
     * 它们不是节点，算进去会让 UI 报「有 1 根线连到其他分区」这种根本不存在的跨区线。
     */
    private static int crossEdgeCount(List<String> edgeIds, Set<String> nodeSet,
                                      Map<String, SplitEdge> edgeById, SplitGraphSource source) {
        int count = 0;
        for (String edgeId : edgeIds) {
            SplitEdge edge = edgeById.get(edgeId);
            if (edge == null || source == null) {
                continue;
            }
            if (!isRealNode(source, edge.sourceCell()) || !isRealNode(source, edge.targetCell())) {
                continue;
            }
            boolean sourceIn = nodeSet.contains(edge.sourceCell());
            boolean targetIn = nodeSet.contains(edge.targetCell());
            if (sourceIn != targetIn) {
                count++;
            }
        }
        return count;
    }

    private static boolean isRealNode(SplitGraphSource source, String cell) {
        return cell != null && !cell.isBlank() && source.node(cell) != null;
    }

    /**
     * 示例元件编号：按 {@code nodeIds} 顺序取展示名前 {@code max} 个。
     */
    private static List<String> sampleComponents(SplitGraphSource source, List<String> nodeIds, int max) {
        List<String> samples = new ArrayList<>();
        for (String nodeId : nodeIds) {
            if (samples.size() >= max) {
                break;
            }
            if (source == null) {
                samples.add(nodeId);
                continue;
            }
            SplitNode node = source.node(nodeId);
            samples.add(node == null ? nodeId : node.displayLabel());
        }
        return samples;
    }

    /**
     * 示例线号：按 {@code edgeIds} 顺序取线号（跳过空号）前 {@code max} 个。
     */
    private static List<String> sampleWires(Map<String, SplitEdge> edgeById, List<String> edgeIds, int max) {
        List<String> samples = new ArrayList<>();
        for (String edgeId : edgeIds) {
            if (samples.size() >= max) {
                break;
            }
            SplitEdge edge = edgeById.get(edgeId);
            if (edge == null) {
                continue;
            }
            String wireNumber = CircuitGraphCutter.wireNumberOf(edge);
            if (wireNumber != null && !wireNumber.isBlank()) {
                samples.add(wireNumber);
            }
        }
        return samples;
    }

    // ------------------------------------------------------------------ 冲突

    private static SplitConflictVO toConflictVo(SplitConflict conflict) {
        SplitConflictVO vo = new SplitConflictVO();
        vo.setNodeId(conflict.nodeId());
        vo.setLabel(conflict.label());
        List<SplitConflictVO.Hit> hits = new ArrayList<>();
        if (conflict.hits() != null) {
            for (SplitConflict.Hit hit : conflict.hits()) {
                SplitConflictVO.Hit hv = new SplitConflictVO.Hit();
                hv.setKeyword(hit.keyword());
                hv.setRuleIndex(hit.ruleIndex());
                hv.setRuleName(hit.ruleName());
                hits.add(hv);
            }
        }
        vo.setHits(hits);
        vo.setOwnerKey(conflict.ownerKey());
        vo.setOwnerName(conflict.ownerName());
        return vo;
    }

    /**
     * 容器冲突装配：{@code groupKeys}/{@code groupNames} 按 {@code sortedKeys} 重排，
     * {@code groupNames} 取最终（去重后）组名，保证与 {@code groups} 顺序、文案一致。
     */
    private static SplitContainerConflictVO toContainerConflictVo(SplitContainerConflict conflict,
                                                                  List<String> sortedKeys,
                                                                  Map<String, String> finalNameByKey) {
        SplitContainerConflictVO vo = new SplitContainerConflictVO();
        vo.setContainerId(conflict.containerId());
        vo.setContainerLabel(conflict.containerLabel());
        vo.setNodeCount(conflict.nodeCount());
        vo.setSampleLabels(copyOrEmpty(conflict.sampleLabels()));

        LinkedHashMap<String, String> nameByKey = new LinkedHashMap<>();
        List<String> keys = conflict.groupKeys() == null ? List.of() : conflict.groupKeys();
        List<String> names = conflict.groupNames() == null ? List.of() : conflict.groupNames();
        for (int i = 0; i < keys.size(); i++) {
            String name = i < names.size() ? names.get(i) : keys.get(i);
            nameByKey.put(keys.get(i), name);
        }

        List<String> orderedKeys = new ArrayList<>();
        List<String> orderedNames = new ArrayList<>();
        for (String key : sortedKeys) {
            if (nameByKey.containsKey(key)) {
                orderedKeys.add(key);
                orderedNames.add(finalNameByKey.getOrDefault(key, nameByKey.get(key)));
            }
        }
        vo.setGroupKeys(orderedKeys);
        vo.setGroupNames(orderedNames);
        return vo;
    }

    // ------------------------------------------------------------------ 工具

    /**
     * 组名去重：重复时加后缀 {@code (2)}、{@code (3)}…（从 2 递增）。
     *
     * <p>{@code used} 用 {@code LinkedHashSet} 记录已用名，保证同一输入整体顺序确定。
     *
     * @param name 原始组名（空白视作空串）
     * @param used 已用名集合（会被就地写入）
     * @return 唯一组名
     */
    public static String dedupName(String name, Set<String> used) {
        String base = name == null ? "" : name;
        if (used.add(base)) {
            return base;
        }
        int suffix = 2;
        while (true) {
            String candidate = base + "(" + suffix + ")";
            if (used.add(candidate)) {
                return candidate;
            }
            suffix++;
        }
    }

    private static Map<String, SplitEdge> indexEdges(SplitGraphSource source) {
        LinkedHashMap<String, SplitEdge> edgeById = new LinkedHashMap<>();
        if (source == null) {
            return edgeById;
        }
        for (SplitEdge edge : source.edges()) {
            edgeById.putIfAbsent(edge.id(), edge);
        }
        return edgeById;
    }

    private static List<String> copyOrEmpty(List<String> list) {
        return list == null ? new ArrayList<>() : new ArrayList<>(list);
    }
}
