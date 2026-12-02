package com.forcartech.common.core.layout.engine;

import com.forcartech.model.dto.graph.x6.X6Node;
import com.forcartech.model.dto.graph.x6.X6PortItem;

import java.util.List;
import java.util.Map;

/** 布局、评分、路由共用的针脚几何；与前端 X6 line / modulePlugPortAnchor 保持一致。 */
public final class PortGeometry {
    /** 与前端 MODULE_PLUG_HEIGHT 同源：模块插头的连线锚点在框外头部。 */
    public static final double PLUG_OUTSET = 16;

    private PortGeometry() { }

    public record Anchor(double x, double y, String group) { }

    public static boolean isModule(String shape) {
        return LayoutConstants.SHAPE_COMPONENT.equals(shape)
                || "circuit-component-incomplete".equals(shape)
                || LayoutConstants.SHAPE_FUSE_BOX.equals(shape);
    }

    public static boolean horizontal(String group) {
        return "left".equals(group) || "right".equals(group);
    }

    public static double defaultAlong(double extent, int index, int count) {
        // X6 line 的默认 strict=false；采用单槽中点，而非 (index+1)/(count+1)。
        return Math.round(extent * (index + 0.5) / Math.max(1, count));
    }

    public static double along(LayoutNode node, LayoutNode.Port port) {
        List<LayoutNode.Port> peers = node.getPorts().stream()
                .filter(p -> java.util.Objects.equals(p.getGroup(), port.getGroup())).toList();
        double extent = horizontal(port.getGroup()) ? node.getHeight() : node.getWidth();
        double normal = isModule(node.getShape()) ? extent * (peers.indexOf(port) + 0.5) / peers.size()
                : defaultAlong(extent, peers.indexOf(port), peers.size());
        return port.getAlong() == null ? normal : port.getAlong();
    }

    public static Anchor anchor(LayoutNode node, String portId) {
        if (node == null) return null;
        LayoutNode.Port port = node.findPort(portId).orElse(null);
        if (port == null) return new Anchor(node.centerX(), node.centerY(), null);
        return at(node.getX(), node.getY(), node.getWidth(), node.getHeight(), port.getGroup(),
                along(node, port), isModule(node.getShape()) ? PLUG_OUTSET : 0);
    }

    public static X6PortItem item(LayoutNode node, LayoutNode.Port port) {
        Map<String, Object> args;
        // 模块使用绝对沿边坐标，普通 X6 line 使用相对默认槽位的偏移量。
        boolean horizontal = horizontal(port.getGroup());
        if (isModule(node.getShape())) {
            args = Map.of(horizontal ? "y" : "x", along(node, port));
        } else {
            List<LayoutNode.Port> peers = node.getPorts().stream()
                    .filter(p -> java.util.Objects.equals(p.getGroup(), port.getGroup())).toList();
            double extent = horizontal ? node.getHeight() : node.getWidth();
            args = Map.of(horizontal ? "dy" : "dx",
                    along(node, port) - defaultAlong(extent, peers.indexOf(port), peers.size()));
        }
        return new X6PortItem(port.getId(), port.getGroup(), blankToNull(port.getDefinition()), blankToNull(port.getPinNo()), args);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    public static double along(X6Node node, X6PortItem item, List<X6PortItem> peers, double width, double height) {
        boolean horizontal = horizontal(item.group());
        double extent = horizontal ? height : width;
        double normal = isModule(node.shape()) ? extent * (peers.indexOf(item) + 0.5) / peers.size()
                : defaultAlong(extent, peers.indexOf(item), peers.size());
        Map<String, Object> args = item.args();
        if (args == null) return normal;
        Object raw = args.get(isModule(node.shape()) ? (horizontal ? "y" : "x") : (horizontal ? "dy" : "dx"));
        if (!(raw instanceof Number number) || !Double.isFinite(number.doubleValue())) return normal;
        return isModule(node.shape()) ? number.doubleValue() : normal + number.doubleValue();
    }

    public static Anchor at(double x, double y, double width, double height, String group, double along, double outset) {
        return switch (group == null ? "top" : group) {
            case "left" -> new Anchor(x - outset, y + along, group);
            case "right" -> new Anchor(x + width + outset, y + along, group);
            case "bottom" -> new Anchor(x + along, y + height + outset, group);
            default -> new Anchor(x + along, y - outset, group);
        };
    }
}
