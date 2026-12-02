package com.forcartech.common.core.split.gate;

import com.forcartech.common.core.split.SplitGraph;
import com.forcartech.common.core.split.model.SplitEdge;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 闸门只读上下文（服务 §2.3.1、S8）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 一次 {@code /ai} 调用构建一次、只读。@{code graph} 为<b>本实现追加</b>字段：
 * 双入口需共享同一份 G1–G6 实现，{@code @Tool} 侧只有上下文（无图）无法确定性展开，
 * 故把图随上下文一并带上（见回传说明）。
 * @param totalNodes     去重、不计容器盒的元件数（G1 分母）
 * @param powerNodeIds   去重电源 id（G1）
 * @param validNodeIds   父图全部真实节点 id（G5）
 * @param units          回路单元（G2）
 * @param nodeIndex      节点 id → 源序（确定性报告）
 * @param p10            组规模下界（G4）
 * @param p90            组规模上界（G4）
 * @param sizeBandSource 组规模区间来源（可审计）
 * @param graph          父图（双入口共享同一 G1–G6 所需）
 */
public record SplitPlanGateContext(int totalNodes, Set<String> powerNodeIds, Set<String> validNodeIds,
                                   List<Set<String>> units, Map<String, Integer> nodeIndex,
                                   int p10, int p90, String sizeBandSource, SplitGraph graph) {

    /**
     * 紧凑构造器：集合/列表兜底不可变。
     */
    public SplitPlanGateContext {
        powerNodeIds = powerNodeIds == null ? Set.of() : Set.copyOf(powerNodeIds);
        validNodeIds = validNodeIds == null ? Set.of() : Set.copyOf(validNodeIds);
        units = units == null ? List.of() : List.copyOf(units);
        nodeIndex = nodeIndex == null ? Map.of() : Map.copyOf(nodeIndex);
    }

    /**
     * 由父图确定性构建上下文。
     *
     * <p>组规模区间默认退化（无历史）：{@code p10 = max(1, floor(totalNodes/20))}、
     * {@code p90 = totalNodes}（<b>放宽</b>：无历史时不应因「整图一组」误判越界），
     * 来源标记 {@code derived(no-history)}。有历史时应由历史组规模分布推导后注入。
     *
     * @param graph 中立图（L0）
     * @return 闸门上下文
     */
    public static SplitPlanGateContext of(SplitGraph graph) {
        List<String> nodeIds = graph.nodeIds();
        int totalNodes = nodeIds.size() - graph.containerIndex().containerIds().size();

        LinkedHashSet<String> powers = new LinkedHashSet<>();
        powers.addAll(graph.powerIndex().powerNodeIds());
        powers.addAll(graph.powerIndex().powerBoxIds());

        LinkedHashMap<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < nodeIds.size(); i++) {
            index.put(nodeIds.get(i), i);
        }

        int p10 = Math.max(1, Math.floorDiv(totalNodes, 20));
        int p90 = Math.max(p10, totalNodes);
        return new SplitPlanGateContext(totalNodes, powers, new LinkedHashSet<>(nodeIds),
                graph.circuitUnits(), index, p10, p90, "derived(no-history)", graph);
    }

    /**
     * 父图全部真实边 id（G5）。
     */
    public Set<String> validEdgeIds() {
        LinkedHashSet<String> edgeIds = new LinkedHashSet<>();
        if (graph != null) {
            for (SplitEdge edge : graph.source().edges()) {
                edgeIds.add(edge.id());
            }
        }
        return edgeIds;
    }
}
