package com.forcartech.common.core.layout.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 联合调整模块位置和沿边针脚位置；仅接受真实走线评分改善的候选，固定轮数保证可复现。 */
public final class PinLayoutOptimizer {
    private static final int ROUNDS = 3;
    private static final int BUDGET = 200;

    private PinLayoutOptimizer() { }

    public static LayoutQuality.Quality optimize(List<LayoutNode> nodes, List<LayoutWire> wires) {
        Map<String, LayoutNode> byId = new LinkedHashMap<>();
        nodes.forEach(n -> byId.put(n.getId(), n));
        Map<String, List<Connection>> connections = new LinkedHashMap<>();
        for (LayoutWire wire : wires) {
            if (wire.isSerialLink()) continue;
            connections.computeIfAbsent(wire.getSourceId(), k -> new ArrayList<>()).add(
                    new Connection(wire.getSourcePortId(), wire.getTargetId(), wire.getTargetPortId()));
            connections.computeIfAbsent(wire.getTargetId(), k -> new ArrayList<>()).add(
                    new Connection(wire.getTargetPortId(), wire.getSourceId(), wire.getSourcePortId()));
        }
        // 分支模块先靠近对应针脚束，再调整连接较多的主模块。插件/绞接点保持组内排列。
        List<LayoutNode> ordered = nodes.stream().filter(n -> PortGeometry.isModule(n.getShape()))
                .sorted(Comparator.comparingInt((LayoutNode n) -> connections.getOrDefault(n.getId(), List.of()).size())
                        .thenComparing(LayoutNode::getId)).toList();
        LayoutQuality.Quality best = LayoutQuality.evaluate(nodes, wires);
        int evaluations = 0;
        for (int round = 0; round < ROUNDS && evaluations < BUDGET; round++) {
            boolean changed = false;
            for (LayoutNode node : ordered) {
                List<Connection> links = connections.getOrDefault(node.getId(), List.of());
                if (links.isEmpty()) continue;
                double delta = 0;
                int count = 0;
                for (Connection link : links) {
                    var own = PortGeometry.anchor(node, link.port());
                    var other = PortGeometry.anchor(byId.get(link.otherNode()), link.otherPort());
                    if (other == null || PortGeometry.horizontal(own.group()) || PortGeometry.horizontal(other.group())) continue;
                    delta += other.x() - own.x();
                    count++;
                }
                if (count > 0 && evaluations < BUDGET) {
                    double oldX = node.getX();
                    double target = Math.round((oldX + delta / count) / LayoutConstants.GRID_STEP) * LayoutConstants.GRID_STEP;
                    if (Math.abs(oldX - target) > 0.5) {
                        node.setX(target);
                        LayoutQuality.Quality candidate = LayoutQuality.evaluate(nodes, wires);
                        evaluations++;
                        if (better(candidate, best, nodes)) {
                            best = candidate;
                            changed = true;
                        } else node.setX(oldX);
                    }
                }
                for (String side : List.of("top", "bottom")) {
                    if (evaluations >= BUDGET) break;
                    List<LayoutNode.Port> ports = node.getPorts().stream().filter(p -> side.equals(p.getGroup())).toList();
                    if (ports.isEmpty()) continue;
                    List<Double> old = ports.stream().map(LayoutNode.Port::getAlong).toList();
                    double[] positions = propose(node, ports, links, byId);
                    if (positions == null) continue;
                    for (int i = 0; i < ports.size(); i++) ports.get(i).setAlong(positions[i]);
                    LayoutQuality.Quality candidate = LayoutQuality.evaluate(nodes, wires);
                    evaluations++;
                    if (better(candidate, best, nodes)) {
                        best = candidate;
                        changed = true;
                    } else {
                        for (int i = 0; i < ports.size(); i++) ports.get(i).setAlong(old.get(i));
                    }
                }
            }
            if (!changed) break;
        }
        return best;
    }

    private record Connection(String port, String otherNode, String otherPort) { }

    private static boolean better(LayoutQuality.Quality candidate, LayoutQuality.Quality best, List<LayoutNode> nodes) {
        return candidate.metrics().overlapPairs() <= best.metrics().overlapPairs()
                && candidate.metrics().diagonalSegments() <= best.metrics().diagonalSegments()
                && candidate.metrics().crossingCount() <= best.metrics().crossingCount()
                && candidate.score() < best.score() - 1e-6 && hasModuleClearance(nodes);
    }

    private static boolean hasModuleClearance(List<LayoutNode> nodes) {
        for (int i = 0; i < nodes.size(); i++) {
            LayoutNode a = nodes.get(i);
            if (!NodeAutoSizer.supports(a.getShape())) continue;
            for (int j = i + 1; j < nodes.size(); j++) {
                LayoutNode b = nodes.get(j);
                if (!NodeAutoSizer.supports(b.getShape()) || a.bottom() <= b.getY() || b.bottom() <= a.getY()) continue;
                // 同层模块需要保留可见留白，矩形仅仅不重叠仍可能出现两个框贴在一起。
                double gap = Math.max(a.getX() - b.right(), b.getX() - a.right());
                if (gap < 48) return false;
            }
        }
        return true;
    }

    private static double[] propose(LayoutNode node, List<LayoutNode.Port> ports,
                                    List<Connection> links, Map<String, LayoutNode> byId) {
        int count = ports.size();
        double[] positions = new double[count];
        double[] halves = new double[count];
        double required = 16;
        for (int i = 0; i < count; i++) {
            LayoutNode.Port port = ports.get(i);
            halves[i] = Math.max(8, TextMetrics.maxWidth(LayoutConstants.FONT_PORT_LABEL,
                    port.getPinNo(), port.getDefinition()) / 2);
            required += halves[i] * 2 + (i == 0 ? 0 : LayoutConstants.PORT_LABEL_GAP);
            double sum = 0;
            int neighbours = 0;
            for (Connection link : links) {
                if (!port.getId().equals(link.port())) continue;
                var other = PortGeometry.anchor(byId.get(link.otherNode()), link.otherPort());
                if (other != null && !PortGeometry.horizontal(other.group())) {
                    sum += other.x() - node.getX();
                    neighbours++;
                }
            }
            positions[i] = neighbours == 0 ? PortGeometry.along(node, port) : sum / neighbours;
        }
        // 手动尺寸和节点宽度作为硬边界，放不下时保留原有位置，不挤压文字也不擅自撑宽。
        if (required > node.getWidth()) return null;
        for (int i = 0; i < count; i++) {
            double min = i == 0 ? 8 + halves[i]
                    : positions[i - 1] + halves[i - 1] + halves[i] + LayoutConstants.PORT_LABEL_GAP;
            positions[i] = Math.max(min, Math.min(positions[i], node.getWidth() - 8 - halves[i]));
        }
        for (int i = count - 1; i >= 0; i--) {
            double max = i == count - 1 ? node.getWidth() - 8 - halves[i]
                    : positions[i + 1] - halves[i + 1] - halves[i] - LayoutConstants.PORT_LABEL_GAP;
            positions[i] = Math.min(max, positions[i]);
        }
        return positions;
    }
}
