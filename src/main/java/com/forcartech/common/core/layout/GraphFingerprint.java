package com.forcartech.common.core.layout;

import com.forcartech.model.dto.graph.x6.X6Edge;
import com.forcartech.model.dto.graph.x6.X6Graph;
import com.forcartech.model.dto.graph.x6.X6Node;
import com.forcartech.model.dto.graph.x6.X6Terminal;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 图语义指纹（设计文档 §3.3）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 只记录"拓扑"：节点 id 集合 + 边端点键集合。坐标、样式、标签一律不入指纹，
 * 因此仅调整排版不会改变指纹。自审循环用它拒绝"改排版把电路改坏"的候选结果。
 */
public record GraphFingerprint(Set<String> nodeIds, Set<String> edgeKeys) {

    /**
     * 从 X6 图提取指纹。
     */
    public static GraphFingerprint of(X6Graph graph) {
        Set<String> ids = new LinkedHashSet<>();
        for (X6Node node : graph.nodes()) {
            if (node != null && node.id() != null) {
                ids.add(node.id());
            }
        }
        Set<String> edges = new LinkedHashSet<>();
        for (X6Edge edge : graph.edges()) {
            if (edge != null) {
                edges.add(edgeKey(edge.source()) + "->" + edgeKey(edge.target()));
            }
        }
        return new GraphFingerprint(ids, edges);
    }

    private static String edgeKey(X6Terminal terminal) {
        if (terminal == null) {
            return "?";
        }
        return trimToEmpty(terminal.cell()) + "#" + trimToEmpty(terminal.port());
    }

    /**
     * 拓扑是否完全一致（record 的 equals 对 Set 逐元素比较，与顺序无关）。
     */
    public boolean sameTopology(GraphFingerprint other) {
        return other != null && nodeIds.equals(other.nodeIds()) && edgeKeys.equals(other.edgeKeys());
    }

    private static String trimToEmpty(String s) {
        return s == null ? "" : s;
    }
}
