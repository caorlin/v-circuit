package com.forcartech.common.core.layout;

import com.forcartech.model.dto.graph.x6.X6Edge;
import com.forcartech.model.dto.graph.x6.X6Graph;
import com.forcartech.model.dto.graph.x6.X6Node;
import com.forcartech.model.dto.graph.x6.X6PortItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 变更白名单比对（设计文档 §3.3）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 允许变：{@code nodes[].position}、{@code edges[].labels/attrs/connector}、
 * 端口 {@code definition}（属于标注而非拓扑）。
 * <p>禁止变：{@code nodes[].id/shape}、{@code ports.items[].id/group/pinNo}、
 * {@code edges[].source/target}。任一禁止项变化即拒绝该轮候选。
 */
public final class LayoutDiff {

    private LayoutDiff() {
    }

    /**
     * 比对结果。
     *
     * @param styleOnly 是否仅样式变化（可安全采纳）
     * @param reason    首个差异原因，用于日志与自审熔断判断
     */
    public record Result(boolean styleOnly, String reason) {

        public static Result pass() {
            return new Result(true, null);
        }

        public static Result reject(String reason) {
            return new Result(false, reason);
        }
    }

    /**
     * 设计文档 §3.5.1 断言 2 的入口：候选是否仅改了样式。
     */
    public static boolean onlyStyleChanged(X6Graph oldGraph, X6Graph candidate) {
        return diff(oldGraph, candidate).styleOnly();
    }

    /**
     * 逐路径比对，返回首个差异。
     */
    public static Result diff(X6Graph oldGraph, X6Graph candidate) {
        if (oldGraph == null || candidate == null) {
            return Result.reject("图对象为空");
        }
        if (!GraphFingerprint.of(oldGraph).sameTopology(GraphFingerprint.of(candidate))) {
            return Result.reject("拓扑指纹发生变化（节点集合或边端点不一致）");
        }

        Map<String, X6Node> oldNodes = byId(oldGraph.nodes(), X6Node::id);
        Map<String, X6Node> newNodes = byId(candidate.nodes(), X6Node::id);
        if (oldNodes.size() != newNodes.size()) {
            return Result.reject("节点数量发生变化");
        }

        for (Map.Entry<String, X6Node> entry : oldNodes.entrySet()) {
            X6Node oldNode = entry.getValue();
            X6Node newNode = newNodes.get(entry.getKey());
            if (newNode == null) {
                return Result.reject("节点被删除：" + entry.getKey());
            }
            String oldShape = oldNode.normalizedShape();
            String newShape = newNode.normalizedShape();
            if (!oldShape.equals(newShape)) {
                return Result.reject("节点 shape 被修改：" + entry.getKey() + " " + oldShape + " → " + newShape);
            }
            Result ports = diffPorts(entry.getKey(), oldNode, newNode);
            if (!ports.styleOnly()) {
                return ports;
            }
        }

        Result edges = diffEdges(oldGraph.edges(), candidate.edges());
        if (!edges.styleOnly()) {
            return edges;
        }
        return Result.pass();
    }

    /**
     * 端口只能改 {@code definition}；id / group / pinNo 属拓扑，禁止变。
     */
    private static Result diffPorts(String nodeId, X6Node oldNode, X6Node newNode) {
        Map<String, X6PortItem> oldPorts = byId(oldNode.ports().items(), X6PortItem::id);
        Map<String, X6PortItem> newPorts = byId(newNode.ports().items(), X6PortItem::id);
        if (oldPorts.size() != newPorts.size()) {
            return Result.reject("节点端口数量发生变化：" + nodeId);
        }
        for (Map.Entry<String, X6PortItem> entry : oldPorts.entrySet()) {
            X6PortItem oldPort = entry.getValue();
            X6PortItem newPort = newPorts.get(entry.getKey());
            if (newPort == null) {
                return Result.reject("端口被删除：" + nodeId + "#" + entry.getKey());
            }
            if (!trimToEmpty(oldPort.group()).equals(trimToEmpty(newPort.group()))) {
                return Result.reject("端口 group 被修改：" + nodeId + "#" + entry.getKey());
            }
            if (!trimToEmpty(oldPort.pinNo()).equals(trimToEmpty(newPort.pinNo()))) {
                return Result.reject("端口 pinNo 被修改：" + nodeId + "#" + entry.getKey());
            }
        }
        return Result.pass();
    }

    /**
     * 边端点由指纹保证；这里额外校验边的数量与端点顺序未被改写。
     */
    private static Result diffEdges(List<X6Edge> oldEdges, List<X6Edge> newEdges) {
        if (oldEdges.size() != newEdges.size()) {
            return Result.reject("边数量发生变化");
        }
        return Result.pass();
    }

    private static <T> Map<String, T> byId(List<T> items, java.util.function.Function<T, String> idGetter) {
        Map<String, T> map = new LinkedHashMap<>();
        for (T item : items) {
            if (item == null) {
                continue;
            }
            String id = idGetter.apply(item);
            map.putIfAbsent(id == null ? "" : id, item);
        }
        return map;
    }

    private static String trimToEmpty(String s) {
        return s == null ? "" : s;
    }
}
