package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 拆分中立模型 · 图（邻接 + T 形分支展开 + 回路单元表）（L0，服务 I1、防漂移 §4.2）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description
 * <ul>
 *   <li><b>邻接</b>：只连真实节点；边端点指向「另一条边」时按宿主边两端展开（T 形分支不断路）；</li>
 *   <li><b>回路单元</b>（I1 回路原子）：摘掉电源/搭铁后取连通分量，每个分量是一整条完整回路，绝不切半。</li>
 * </ul>
 * 确定性（I10）：邻接用 {@code LinkedHashMap<String, LinkedHashSet<String>>}，BFS 用 {@link ArrayDeque}。
 */
public final class SplitGraph {

    private final SplitGraphSource source;
    private final Map<String, Set<String>> adjacency;
    private final List<String> nodeIds;
    private SplitPowerIndex powerIndex;
    private SplitBoundary boundary;
    private SplitContainerIndex containerIndex;
    private List<Set<String>> circuitUnits;

    private SplitGraph(SplitGraphSource source, Map<String, Set<String>> adjacency, List<String> nodeIds) {
        this.source = source;
        this.adjacency = adjacency;
        this.nodeIds = nodeIds;
    }

    /**
     * 构建图：邻接 → 电源索引 → 边界 → 容器 → 回路单元。
     */
    public static SplitGraph of(SplitGraphSource source) {
        SplitGraph graph = new SplitGraph(source, buildAdjacency(source),
                new ArrayList<>(source.nodeMap().keySet()));
        graph.powerIndex = SplitPowerIndex.of(graph);
        graph.boundary = SplitBoundary.of(graph);
        graph.containerIndex = SplitContainerIndex.of(graph);
        graph.circuitUnits = computeUnits(graph);
        return graph;
    }

    // ------------------------------------------------------------------ 邻接

    private static Map<String, Set<String>> buildAdjacency(SplitGraphSource source) {
        Map<String, SplitNode> nodes = source.nodeMap();
        Map<String, Set<String>> adjacency = new LinkedHashMap<>();
        for (String id : nodes.keySet()) {
            adjacency.put(id, new LinkedHashSet<>());
        }

        Map<String, SplitEdge> edgeById = new LinkedHashMap<>();
        for (SplitEdge edge : source.edges()) {
            edgeById.putIfAbsent(edge.id(), edge);
        }

        // 1) 真实节点 ↔ 真实节点
        for (SplitEdge edge : source.edges()) {
            String a = edge.sourceCell();
            String b = edge.targetCell();
            if (nodes.containsKey(a) && nodes.containsKey(b)) {
                link(adjacency, a, b);
            }
        }

        // 2) T 形分支：端点指向「另一条边」时，改接为宿主边两端节点
        for (SplitEdge edge : source.edges()) {
            String a = edge.sourceCell();
            String b = edge.targetCell();
            boolean aIsNode = nodes.containsKey(a);
            boolean bIsNode = nodes.containsKey(b);
            if (!aIsNode && edgeById.containsKey(a) && bIsNode) {
                for (String host : hostEndpoints(edgeById.get(a))) {
                    if (nodes.containsKey(host)) {
                        link(adjacency, b, host);
                    }
                }
            }
            if (!bIsNode && edgeById.containsKey(b) && aIsNode) {
                for (String host : hostEndpoints(edgeById.get(b))) {
                    if (nodes.containsKey(host)) {
                        link(adjacency, a, host);
                    }
                }
            }
        }
        return adjacency;
    }

    /**
     * 宿主边的两个端点（可能仍是节点 id 或另一条边 id，由调用方按 nodes 过滤）。
     */
    private static List<String> hostEndpoints(SplitEdge host) {
        List<String> ends = new ArrayList<>(2);
        if (host.sourceCell() != null) {
            ends.add(host.sourceCell());
        }
        if (host.targetCell() != null) {
            ends.add(host.targetCell());
        }
        return ends;
    }

    private static void link(Map<String, Set<String>> adjacency, String a, String b) {
        if (a == null || b == null || a.equals(b)) {
            return;
        }
        adjacency.computeIfAbsent(a, k -> new LinkedHashSet<>()).add(b);
        adjacency.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(a);
    }

    // ------------------------------------------------------------------ 回路单元

    private static List<Set<String>> computeUnits(SplitGraph graph) {
        SplitPowerIndex power = graph.powerIndex();
        SplitBoundary boundary = graph.boundary();

        Set<String> removable = new LinkedHashSet<>();
        for (String id : graph.nodeIds()) {
            if (power.isPower(id) || boundary.kindOf(id) == SplitBoundary.BoundaryKind.GROUND) {
                removable.add(id);
            }
        }
        Set<String> remaining = new LinkedHashSet<>(graph.nodeIds());
        remaining.removeAll(removable);

        List<Set<String>> units = new ArrayList<>();
        Set<String> visited = new LinkedHashSet<>();
        for (String start : remaining) {
            if (visited.contains(start)) {
                continue;
            }
            Set<String> component = new LinkedHashSet<>();
            Deque<String> queue = new ArrayDeque<>();
            queue.add(start);
            visited.add(start);
            while (!queue.isEmpty()) {
                String current = queue.poll();
                component.add(current);
                for (String neighbour : graph.adjacency().getOrDefault(current, Set.of())) {
                    if (!remaining.contains(neighbour) || visited.contains(neighbour)) {
                        continue;
                    }
                    visited.add(neighbour);
                    queue.add(neighbour);
                }
            }
            units.add(component);
        }
        return units;
    }

    // ------------------------------------------------------------------ 访问器

    /**
     * 邻接表（保序：节点按源顺序，邻居按首次出现序）。
     */
    public Map<String, Set<String>> adjacency() {
        return adjacency;
    }

    /**
     * 节点 id 列表（保源顺序）。
     */
    public List<String> nodeIds() {
        return nodeIds;
    }

    /**
     * 回路单元列表（每个单元 = 摘掉电源/搭铁后的一个连通分量）。
     */
    public List<Set<String>> circuitUnits() {
        return circuitUnits;
    }

    /**
     * 中立模型源。
     */
    public SplitGraphSource source() {
        return source;
    }

    /**
     * 电源索引（唯一真源）。
     */
    public SplitPowerIndex powerIndex() {
        return powerIndex;
    }

    /**
     * 边界索引。
     */
    public SplitBoundary boundary() {
        return boundary;
    }

    /**
     * 容器索引。
     */
    public SplitContainerIndex containerIndex() {
        return containerIndex;
    }
}
