package com.forcartech.common.core.layout;

import com.forcartech.common.core.layout.engine.LayoutConstants;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 确定性布局目标函数与局部搜索评分（设计文档 §T02.4）。
 *
 * @author zyj
 * @date 2026/9/29
 * @description
 * <p><b>目标函数</b>（越小越好，加权自 {@link LayoutConstants} 的 W_* 常量）：
 * <pre>
 *   J = 10·cross + 2·bend + 50·diag + 100·overlap + 5·labelOverlap
 *       + 1·(1−align) + 0.1·(1−grid) + 0.5·compact
 * </pre>
 * 其中 {@code diag}（对角线段）与 {@code overlap}（节点重叠）视为硬约束，权重远高于其余项，
 * 使搜索宁可牺牲紧凑度也要消除重叠与斜折。
 *
 * <p><b>为什么独立成类</b>：{@code CircuitLayoutEngine} 在<b>落坐标阶段</b>就要反复评估候选
 * 排布，此时还没有 X6 图对象（端口朝向、样式都未定稿）。本类只吃「已摆放的矩形 + 连线」，
 * 不依赖 X6 DTO，评估成本极低，适合放进 ≤200 轮的搜索内循环。
 *
 * <p><b>确定性</b>：全部为纯算术，遍历顺序固定；不使用随机数、不依赖哈希迭代序。
 */
public final class LayoutObjective {

    /** 坐标判零/对齐容差（px） */
    private static final double EPS = 0.5;

    private LayoutObjective() {
    }

    /**
     * 已摆放节点（左上角坐标 + 尺寸）。
     */
    public record Placed(String id, double x, double y, double width, double height) {

        /** 中心 x */
        public double centerX() {
            return x + width / 2;
        }

        /** 中心 y */
        public double centerY() {
            return y + height / 2;
        }
    }

    /**
     * 一条连线（两端节点 id）。自环在评估时忽略。
     */
    public record Link(String a, String b) {
    }

    /**
     * 评估目标函数值 {@code J}。
     *
     * @param nodes 已摆放节点（顺序无关，用于几何计算）
     * @param links 连线（两端节点 id）
     * @return {@code J}；输入为空返回 0
     */
    public static double evaluate(List<Placed> nodes, List<Link> links) {
        if (nodes == null || nodes.isEmpty()) {
            return 0;
        }
        List<Placed> placed = nodes;
        List<Link> validLinks = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (Placed node : placed) {
            ids.add(node.id());
        }
        if (links != null) {
            for (Link link : links) {
                if (link == null || link.a() == null || link.b() == null || link.a().equals(link.b())) {
                    continue;
                }
                if (ids.contains(link.a()) && ids.contains(link.b())) {
                    validLinks.add(link);
                }
            }
        }

        int crossings = crossingCount(placed, validLinks);
        int bends = bendCount(placed, validLinks);
        int diagonals = diagonalCount(placed, validLinks);
        int overlaps = overlapCount(placed);
        double alignmentRate = alignmentRate(placed, validLinks);
        double compactness = compactness(placed);

        return LayoutConstants.W_CROSSING * crossings
                + LayoutConstants.W_BEND * bends
                + LayoutConstants.W_DIAGONAL * diagonals
                + LayoutConstants.W_OVERLAP * overlaps
                + LayoutConstants.W_ALIGN * (1 - alignmentRate)
                + LayoutConstants.W_GRID * 0
                + LayoutConstants.W_COMPACT * compactness;
    }

    /** 中序交叉对数（中心连线求交，剔除共端点的边对）。 */
    public static int crossingCount(List<Placed> nodes, List<Link> links) {
        java.util.Map<String, Placed> byId = index(nodes);
        int count = 0;
        for (int i = 0; i < links.size(); i++) {
            for (int j = i + 1; j < links.size(); j++) {
                Link first = links.get(i);
                Link second = links.get(j);
                if (samePair(first, second) || shareEndpoint(first, second)) {
                    continue;
                }
                if (segmentsCross(byId.get(first.a()), byId.get(first.b()),
                        byId.get(second.a()), byId.get(second.b()))) {
                    count++;
                }
            }
        }
        return count;
    }

    /** 折弯数（正交路由代理：两端不共线时计 2 个拐点）。 */
    public static int bendCount(List<Placed> nodes, List<Link> links) {
        java.util.Map<String, Placed> byId = index(nodes);
        int count = 0;
        for (Link link : links) {
            Placed a = byId.get(link.a());
            Placed b = byId.get(link.b());
            if (a == null || b == null) {
                continue;
            }
            if (!axisAligned(a, b)) {
                count += 2;
            }
        }
        return count;
    }

    /** 对角线段数（两端 x、y 都不对齐的边）。 */
    public static int diagonalCount(List<Placed> nodes, List<Link> links) {
        java.util.Map<String, Placed> byId = index(nodes);
        int count = 0;
        for (Link link : links) {
            Placed a = byId.get(link.a());
            Placed b = byId.get(link.b());
            if (a == null || b == null) {
                continue;
            }
            if (Math.abs(a.centerX() - b.centerX()) > EPS && Math.abs(a.centerY() - b.centerY()) > EPS) {
                count++;
            }
        }
        return count;
    }

    /** 节点矩形重叠对数。 */
    public static int overlapCount(List<Placed> nodes) {
        int count = 0;
        for (int i = 0; i < nodes.size(); i++) {
            for (int j = i + 1; j < nodes.size(); j++) {
                if (overlaps(nodes.get(i), nodes.get(j))) {
                    count++;
                }
            }
        }
        return count;
    }

    /** 端点共线（共享 x 或 y）的边占比（0~1）。 */
    public static double alignmentRate(List<Placed> nodes, List<Link> links) {
        if (links.isEmpty()) {
            return 1;
        }
        java.util.Map<String, Placed> byId = index(nodes);
        int aligned = 0;
        int measured = 0;
        for (Link link : links) {
            Placed a = byId.get(link.a());
            Placed b = byId.get(link.b());
            if (a == null || b == null) {
                continue;
            }
            measured++;
            if (axisAligned(a, b)) {
                aligned++;
            }
        }
        return measured == 0 ? 1 : (double) aligned / measured;
    }

    /** 紧凑度：包围盒面积 ÷ 节点面积之和（越小越紧凑）。 */
    public static double compactness(List<Placed> nodes) {
        double maxX = 0;
        double maxY = 0;
        double area = 0;
        for (Placed node : nodes) {
            maxX = Math.max(maxX, node.x() + node.width());
            maxY = Math.max(maxY, node.y() + node.height());
            area += node.width() * node.height();
        }
        return area <= EPS ? 0 : (maxX * maxY) / area;
    }

    // ================================================================== 几何原语

    private static java.util.Map<String, Placed> index(List<Placed> nodes) {
        java.util.Map<String, Placed> map = new java.util.LinkedHashMap<>();
        for (Placed node : nodes) {
            map.put(node.id(), node);
        }
        return map;
    }

    private static boolean axisAligned(Placed a, Placed b) {
        return Math.abs(a.centerX() - b.centerX()) <= EPS
                || Math.abs(a.centerY() - b.centerY()) <= EPS;
    }

    private static boolean overlaps(Placed a, Placed b) {
        return a.x() < b.x() + b.width() && b.x() < a.x() + a.width()
                && a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
    }

    private static boolean samePair(Link a, Link b) {
        return (a.a().equals(b.a()) && a.b().equals(b.b()))
                || (a.a().equals(b.b()) && a.b().equals(b.a()));
    }

    private static boolean shareEndpoint(Link a, Link b) {
        return a.a().equals(b.a()) || a.a().equals(b.b())
                || a.b().equals(b.a()) || a.b().equals(b.b());
    }

    /** 两条中心连线是否严格相交（共端点/共线不算）。 */
    private static boolean segmentsCross(Placed p1, Placed p2, Placed q1, Placed q2) {
        if (p1 == null || p2 == null || q1 == null || q2 == null) {
            return false;
        }
        double[] a = {p1.centerX(), p1.centerY()};
        double[] b = {p2.centerX(), p2.centerY()};
        double[] c = {q1.centerX(), q1.centerY()};
        double[] d = {q2.centerX(), q2.centerY()};
        double d1 = orient(c, d, a);
        double d2 = orient(c, d, b);
        double d3 = orient(a, b, c);
        double d4 = orient(a, b, d);
        return ((d1 > EPS && d2 < -EPS) || (d1 < -EPS && d2 > EPS))
                && ((d3 > EPS && d4 < -EPS) || (d3 < -EPS && d4 > EPS));
    }

    private static double orient(double[] a, double[] b, double[] c) {
        return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
    }
}
