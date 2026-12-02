package com.forcartech.common.core.layout.engine;

import com.forcartech.model.dto.graph.x6.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 使用真实针脚和最终正交通道评分，搜索与输出共用同一条路由路径。 */
public final class LayoutQuality {
    private LayoutQuality() { }

    public record Quality(LayoutMetrics metrics, double wireLength, double area, double score) { }

    public static Map<String, List<X6Position>> routes(List<LayoutNode> nodes, List<LayoutWire> wires) {
        Map<String, LayoutNode> byId = new LinkedHashMap<>();
        List<double[]> boxes = new ArrayList<>();
        for (LayoutNode node : nodes) {
            byId.put(node.getId(), node);
            if (!LayoutConstants.SHAPE_FUSE_BOX.equals(node.getShape())) {
                boxes.add(new double[]{node.getX(), node.getY(), node.right(), node.bottom()});
            }
        }
        List<OrthogonalRouter.Request> requests = new ArrayList<>();
        for (LayoutWire wire : wires) {
            var source = PortGeometry.anchor(byId.get(wire.getSourceId()), wire.getSourcePortId());
            var target = PortGeometry.anchor(byId.get(wire.getTargetId()), wire.getTargetPortId());
            if (source == null || target == null) continue;
            requests.add(new OrthogonalRouter.Request(wire.key(),
                    new OrthogonalRouter.Point(source.x(), source.y()), source.group(),
                    new OrthogonalRouter.Point(target.x(), target.y()), target.group(), boxes));
        }
        Map<String, List<X6Position>> result = new LinkedHashMap<>();
        OrthogonalRouter.routeAll(requests).forEach((key, points) -> result.put(key,
                points.stream().map(p -> new X6Position(p.x(), p.y())).toList()));
        return result;
    }

    public static X6Node node(LayoutNode node, double ox, double oy) {
        return new X6Node(node.getId(), node.getShape(), node.getLabel() == null || node.getLabel().isBlank() ? null : node.getLabel(),
                new X6Position(node.getX() + ox, node.getY() + oy),
                new X6Size(node.getWidth(), node.getHeight()),
                new X6Ports(node.getPorts().stream().map(p -> PortGeometry.item(node, p)).toList()),
                node.getPluginGroupKey() == null ? node.getSplitOriginId() : node.getPluginGroupKey(), node.getBand());
    }

    public static Quality evaluate(List<LayoutNode> nodes, List<LayoutWire> wires) {
        if (nodes.isEmpty()) return new Quality(LayoutMetrics.of(null), 0, 0, 0);
        Map<String, List<X6Position>> routes = routes(nodes, wires);
        Map<String, LayoutNode> byId = new LinkedHashMap<>();
        nodes.forEach(n -> byId.put(n.getId(), n));
        List<X6Edge> edges = new ArrayList<>();
        double length = 0;
        for (LayoutWire wire : wires) {
            var source = PortGeometry.anchor(byId.get(wire.getSourceId()), wire.getSourcePortId());
            var target = PortGeometry.anchor(byId.get(wire.getTargetId()), wire.getTargetPortId());
            if (source == null || target == null) continue;
            List<X6Position> vertices = routes.getOrDefault(wire.key(), List.of());
            edges.add(new X6Edge(new X6Terminal(wire.getSourceId(), wire.getSourcePortId()),
                    new X6Terminal(wire.getTargetId(), wire.getTargetPortId()), List.of(), null, null, vertices));
            double x = source.x(), y = source.y();
            for (X6Position p : vertices) {
                length += Math.abs(p.x() - x) + Math.abs(p.y() - y);
                x = p.x();
                y = p.y();
            }
            length += Math.abs(target.x() - x) + Math.abs(target.y() - y);
        }
        X6Graph graph = new X6Graph(nodes.stream().map(n -> node(n, 0, 0)).toList(), edges,
                X6Graph.LAYOUT_DETERMINISTIC);
        LayoutMetrics metrics = LayoutMetrics.of(graph);
        double minX = nodes.stream().mapToDouble(LayoutNode::getX).min().orElse(0);
        double minY = nodes.stream().mapToDouble(LayoutNode::getY).min().orElse(0);
        double area = (nodes.stream().mapToDouble(LayoutNode::right).max().orElse(0) - minX)
                * (nodes.stream().mapToDouble(LayoutNode::bottom).max().orElse(0) - minY);
        // 数量项不使用比例，避免大图中增加一条直线的收益被稀释。长度和面积采用画布单位归一化。
        double score = metrics.overlapPairs() * 10000.0 + metrics.diagonalSegments() * 1000.0
                + metrics.crossingCount() * 100.0 + metrics.edgeOverlapPairs() * 120.0
                + metrics.bendCount() * 8.0 + metrics.labelOverlapRate() * 100.0
                + (1 - metrics.alignmentRate()) * wires.size() * 12.0 + length / 100.0 + area / 100000.0;
        return new Quality(metrics, length, area, score);
    }
}
