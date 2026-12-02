package com.forcartech.common.core.layout.engine;

import com.forcartech.model.dto.graph.x6.X6Edge;
import com.forcartech.model.dto.graph.x6.X6Graph;
import com.forcartech.model.dto.graph.x6.X6Node;
import com.forcartech.model.dto.graph.x6.X6PortItem;
import com.forcartech.model.dto.graph.x6.X6Position;
import com.forcartech.model.dto.graph.x6.X6Terminal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 布局原始度量（可被单测直接断言）。
 *
 * @author zyj
 * @date 2026/9/29
 * @description
 * <p>与 {@link com.forcartech.common.core.layout.LayoutScorer} 的区别：评分器把「好不好」压成 0~100 分
 * 供采纳闸门用；本类输出<b>原始指标</b>，不预置权重，便于做改动前后的逐项对比与回归断言。
 *
 * <p><b>口径说明</b>：
 * <ul>
 *   <li>所有指标基于<b>真实几何</b>：端口锚点由节点坐标 + group + 同侧序号算出（与前端 X6
 *       {@code PORT_GROUPS} 同源），边折线取 {@code edges[].vertices}，无折点时退化为「源锚点 → 目标锚点」
 *       直连段；</li>
 *   <li>{@code edgeOverlapPairs} 一律按<b>真实折线</b>判定，不再用「节点中心连线」做代理；</li>
 *   <li>全部为纯算术，无随机、无哈希迭代序，同一张图永远得到同一组指标。</li>
 * </ul>
 *
 * @param crossingCount    相邻/跨层边之间的中序交叉对数（真实折线求交，剔除共端点相交）
 * @param bendCount        折弯点总数。有 vertices 时取 vertices 数；无 vertices 时按
 *                         {@link #polylineOf} 建模路径的拐点数计（共线 → 0，不共线 → 1，
 *                         见 {@link #bendCountOf} 关于同侧端口实际为 Z 形（2 拐点）的说明）
 * @param diagonalSegments 对角线段数（既非水平也非竖直的段），正交路由下应为 0
 * @param overlapPairs     节点矩形重叠对数
 * @param edgeOverlapPairs 导线折线共线且实质重叠的对数（按真实折线）
 * @param labelOverlapRate 同侧端口标签相压比例（0~1，越低越好）
 * @param alignmentRate    端点共线（共享轴偏移 ≤ {@link #ALIGN_TOLERANCE}）的边占比（0~1，越高越好）。
 *                         容差取 6 是为了与前端 {@code STRAIGHTEN_TOLERANCE} 同口径 —— 前端在
 *                         偏移 ≤6px 时会把导线拉直渲染，度量必须跟着「用户看到的」算，
 *                         否则一条视觉上的直线会被报成折线
 * @param gridSnapRate     坐标落在 {@link LayoutConstants#GRID_STEP} 整数倍的占比（0~1，目标 1）
 * @param compactness      画布包围盒面积 / 节点面积之和（越小越紧凑）
 */
public record LayoutMetrics(int crossingCount, int bendCount, int diagonalSegments,
                            int overlapPairs, int edgeOverlapPairs,
                            double labelOverlapRate, double alignmentRate,
                            double gridSnapRate, double compactness) {

    /** 坐标/边长判零容差 */
    private static final double EPS = 1e-6;
    /** 对角线段判定容差（px）：倾斜量小于此值的段视为水平/竖直（视觉上仍是正交线） */
    private static final double DIAGONAL_TOLERANCE = 0.5;
    /**
     * 共线对齐容差（px）：两端锚点在共享轴上的偏移不超过此值即算「一条直线」。
     *
     * <p><b>必须是 6 而不是 0.5</b>：前端 {@code registerStraighteningRouter()} 的
     * {@code STRAIGHTEN_TOLERANCE = 6} —— 偏移 ≤6px 时前端会把导线拉直渲染成零拐点，
     * 后端 {@code LayoutAligner.ALIGN_TOL} 也按 6 收敛。度量若用 0.5，就会把「用户眼里
     * 的一条直线」报成带拐点的折线（实测 35 条直线全被计成 bend），指标与观感脱节。
     *
     * <p>⚠️ 与 {@link #DIAGONAL_TOLERANCE} 是两件事：那个判的是「段是否水平/竖直」
     * （喂给斜线硬约束守门），这个判的是「两端是否共线」（喂给 bend/align），不要合并。
     */
    private static final double ALIGN_TOLERANCE = 6.0;
    /** 两段折线共线判定的垂距容差（px） */
    private static final double COLLINEAR_TOLERANCE = 15.0;
    /** 网格吸附判定容差（px，坐标为整数倍，允许极小浮点误差） */
    private static final double GRID_TOLERANCE = 0.01;
    /** 重合判定要求的最小投影重叠长度（px） */
    private static final double MIN_OVERLAP_LENGTH = 50.0;
    /** 过短的段不参与重合/交叉判定（px） */
    private static final double MIN_SEGMENT_LENGTH = 1.0;

    /**
     * 计算一张图的全部原始指标。
     *
     * @param graph 确定性布局产物；null / 空图返回全 0 指标
     */
    public static LayoutMetrics of(X6Graph graph) {
        if (graph == null || graph.nodes().isEmpty()) {
            return new LayoutMetrics(0, 0, 0, 0, 0, 0, 0, graph == null ? 0 : 1.0, 0);
        }
        Map<String, X6Node> nodeById = graph.nodeById();
        List<double[][]> polylines = new ArrayList<>();
        List<String> pairKeys = new ArrayList<>();
        List<String[]> endpoints = new ArrayList<>();
        for (X6Edge edge : graph.edges()) {
            Polyline polyline = polylineOf(edge, nodeById);
            if (polyline == null) {
                continue;
            }
            polylines.add(polyline.points());
            // 仅同一对针脚的双色叠线去重；同一对设备的不同针脚仍须检查交叉。
            String sourceKey = edge.source().cell() + "|" + edge.source().port();
            String targetKey = edge.target().cell() + "|" + edge.target().port();
            pairKeys.add(nodePairKey(sourceKey, targetKey));
            endpoints.add(new String[]{sourceKey, targetKey});
        }

        int diagonal = 0;
        int bends = 0;
        int aligned = 0;
        for (int i = 0; i < polylines.size(); i++) {
            double[][] points = polylines.get(i);
            for (int s = 0; s + 1 < points.length; s++) {
                double dx = points[s + 1][0] - points[s][0];
                double dy = points[s + 1][1] - points[s][1];
                if (Math.abs(dx) > DIAGONAL_TOLERANCE && Math.abs(dy) > DIAGONAL_TOLERANCE) {
                    diagonal++;
                }
            }
            bends += bendCountOf(points);
            if (isAxisAligned(points)) {
                aligned++;
            }
        }

        int crossings = countCrossings(polylines, pairKeys);
        int edgeOverlaps = countEdgeOverlaps(polylines, pairKeys, endpoints);

        return new LayoutMetrics(
                crossings,
                bends,
                diagonal,
                countNodeOverlaps(graph),
                edgeOverlaps,
                labelOverlapRate(graph),
                polylines.isEmpty() ? 0 : round4((double) aligned / polylines.size()),
                gridSnapRate(graph),
                compactness(graph));
    }

    /**
     * 紧凑度：画布包围盒面积 ÷ 节点面积之和。越接近 1 越紧凑，越大越空旷。
     */
    public static double compactness(X6Graph graph) {
        double maxX = 0;
        double maxY = 0;
        double nodeArea = 0;
        for (X6Node node : graph.nodes()) {
            if (node == null || node.position() == null || !node.position().isPresent()) {
                continue;
            }
            double[] size = sizeOf(node);
            maxX = Math.max(maxX, node.position().x() + size[0]);
            maxY = Math.max(maxY, node.position().y() + size[1]);
            nodeArea += size[0] * size[1];
        }
        if (nodeArea <= EPS) {
            return 0;
        }
        return round4((maxX * maxY) / nodeArea);
    }

    /**
     * 网格吸附率：所有节点坐标 (x,y) 落在 {@link LayoutConstants#GRID_STEP} 整数倍的占比。
     */
    public static double gridSnapRate(X6Graph graph) {
        int total = 0;
        int snapped = 0;
        for (X6Node node : graph.nodes()) {
            if (node == null || node.position() == null || !node.position().isPresent()) {
                continue;
            }
            total += 2;
            if (isOnGrid(node.position().x())) {
                snapped++;
            }
            if (isOnGrid(node.position().y())) {
                snapped++;
            }
        }
        return total == 0 ? 1.0 : round4((double) snapped / total);
    }

    /**
     * 节点矩形重叠对数（用节点真实尺寸，缺失时回退 shape 基线）。
     */
    public static int countNodeOverlaps(X6Graph graph) {
        List<X6Node> positioned = new ArrayList<>();
        for (X6Node node : graph.nodes()) {
            if (node != null && node.position() != null && node.position().isPresent()) {
                positioned.add(node);
            }
        }
        int count = 0;
        for (int i = 0; i < positioned.size(); i++) {
            for (int j = i + 1; j < positioned.size(); j++) {
                if (rectsOverlap(positioned.get(i), positioned.get(j))) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * 同侧端口标签相压比例。
     *
     * <p>X6 把同组端口按 {@code width/(k+1)} 均分，相邻锚点间距小于「两个标签半宽之和」即判为相压。
     */
    public static double labelOverlapRate(X6Graph graph) {
        long pairs = 0;
        long overlapped = 0;
        for (X6Node node : graph.nodes()) {
            if (node == null) {
                continue;
            }
            Map<String, List<X6PortItem>> byGroup = portsByGroup(node);
            for (Map.Entry<String, List<X6PortItem>> entry : byGroup.entrySet()) {
                List<X6PortItem> peers = entry.getValue();
                if (peers.size() < 2) {
                    continue;
                }
                double[] size = sizeOf(node);
                for (int i = 1; i < peers.size(); i++) {
                    pairs++;
                    double need = PortGeometry.horizontal(entry.getKey()) ? LayoutConstants.FONT_PORT_LABEL + 4
                            : labelWidth(peers.get(i)) / 2 + labelWidth(peers.get(i - 1)) / 2;
                    double step = Math.abs(PortGeometry.along(node, peers.get(i), peers, size[0], size[1])
                            - PortGeometry.along(node, peers.get(i - 1), peers, size[0], size[1]));
                    if (step < need - 0.01) {
                        overlapped++;
                    }
                }
            }
        }
        return pairs == 0 ? 0 : round4((double) overlapped / pairs);
    }

    // ================================================================== 折线

    /** 一条边的几何折线（真实端点锚点 + 折点）。 */
    private record Polyline(double[][] points) {
    }

    private static Polyline polylineOf(X6Edge edge, Map<String, X6Node> nodeById) {
        if (edge == null || edge.source() == null || edge.target() == null) {
            return null;
        }
        if (edge.source().cell() != null && edge.source().cell().equals(edge.target().cell())) {
            // 自环：不参与交叉/重合统计
            return null;
        }
        double[] start = anchorOf(nodeById.get(edge.source().cell()), edge.source());
        double[] end = anchorOf(nodeById.get(edge.target().cell()), edge.target());
        if (start == null || end == null) {
            return null;
        }
        List<X6Position> vertices = edge.vertices();
        if (vertices.isEmpty()) {
            // 无折点 = 前端用自己的 orth 路由渲染：两端共线时是一条直线（0 拐点），
            // 否则是一条直角折线（1 拐点）。这里按「会渲染成什么样」建模 —— 直接连成斜线
            // 会把 diag 误判为非正交（前端并不会画斜线），交叉/重合判定也会失真。
            // 共线判据必须与 isAxisAligned 同一套容差（ALIGN_TOLERANCE）：否则「偏移 3px、
            // 前端渲染成直线」的边会被建模成 3 点折线，白捡一个 bend、还拉低 alignmentRate。
            double[] onAxis = snapToSharedAxis(start, end);
            if (onAxis != null) {
                // 共线：前端拉直后是一条竖直/水平直线。必须把端点**吸附到主轴**上再建模，
                // 直接连 [start, end] 会留下 ≤6px 的横向漂移，被 diag 判定当成斜线段
                // （实测 31 条共线边全部误报成 diag，进而触发正交折点路径的硬约束回退）。
                return new Polyline(new double[][]{start, onAxis});
            }
            // 直角折线的拐点位置：水平先行（与 X6 orth 路由同为先出后拐的形态，仅作度量近似）
            return new Polyline(new double[][]{start, new double[]{end[0], start[1]}, end});
        }
        double[][] points = new double[vertices.size() + 2][];
        points[0] = start;
        for (int i = 0; i < vertices.size(); i++) {
            X6Position v = vertices.get(i);
            points[i + 1] = new double[]{
                    v == null || v.x() == null ? 0 : v.x(),
                    v == null || v.y() == null ? 0 : v.y()};
        }
        points[points.length - 1] = end;
        return new Polyline(points);
    }

    /**
     * 端口锚点。group 决定贴哪条边，同侧内按序号均分（与前端 X6 {@code PORT_GROUPS} 同源）。
     */
    private static double[] anchorOf(X6Node node, X6Terminal terminal) {
        if (node == null || node.position() == null || !node.position().isPresent()) {
            return null;
        }
        double[] size = sizeOf(node);
        double x = node.position().x();
        double y = node.position().y();
        X6PortItem item = terminal.port() == null ? null : node.findPort(terminal.port()).orElse(null);
        if (item == null) {
            // 无端口（绞接点侧）：取节点中心
            return new double[]{x + size[0] / 2, y + size[1] / 2};
        }
        String group = X6Node.normalizeGroup(item.group());
        List<X6PortItem> peers = portsByGroup(node).getOrDefault(group, List.of(item));
        double along = PortGeometry.along(node, item, peers, size[0], size[1]);
        var anchor = PortGeometry.at(x, y, size[0], size[1], group, along,
                PortGeometry.isModule(node.shape()) ? PortGeometry.PLUG_OUTSET : 0);
        return new double[]{anchor.x(), anchor.y()};
    }

    private static int bendCountOf(double[][] points) {
        if (points.length == 2) {
            // 2 点只可能来自「无折点 + 两端共线」（见 polylineOf）→ 渲染出来就是一条直线。
            // 这里的 isAxisAligned 是与产出侧同一套容差的自证，防御 polylineOf 将来放宽条件。
            return isAxisAligned(points) ? 0 : 2;
        }
        // 有显式折点：拐点数 = 中间点数。
        // ⚠️ 无折点且两端不共线时 polylineOf 建模成 3 点「先横后竖」的 L 形（1 拐点），
        // 而前端 orth 对同侧端口实际渲染成 Z 形（2 拐点）—— 此处按「建模路径的拐点数」
        // 计，会少算 1。保留该近似：改成按端口侧分别建模会同时改变交叉/重合的输入，
        // 影响面超出本指标，单独评估。
        return points.length - 2;
    }

    private static boolean isAxisAligned(double[][] points) {
        if (points.length < 2) {
            return false;
        }
        double[] start = points[0];
        boolean vertical = true, horizontal = true;
        for (double[] point : points) {
            vertical &= Math.abs(point[0] - start[0]) <= DIAGONAL_TOLERANCE;
            horizontal &= Math.abs(point[1] - start[1]) <= DIAGONAL_TOLERANCE;
        }
        // 绕过障碍后回到同一轴不算直线，必须检查完整路径，而非只检查两个端点。
        return vertical || horizontal;
    }

    /**
     * 两端在某一共享轴上共线时，返回把终点吸附到该轴上的点；不共线返回 {@code null}。
     *
     * <p>竖直优先（与前端 orth 对同侧竖向端口的渲染一致）：|Δx| 达标就把终点 x 拉到起点 x，
     * 否则 |Δy| 达标就把终点 y 拉到起点 y。吸附后的段严格水平/竖直，
     * 既不会被 {@link #DIAGONAL_TOLERANCE} 误判成斜线，交叉/重合判定也更接近真实走线。
     */
    private static double[] snapToSharedAxis(double[] start, double[] end) {
        if (Math.abs(start[0] - end[0]) <= ALIGN_TOLERANCE) {
            return new double[]{start[0], end[1]};
        }
        if (Math.abs(start[1] - end[1]) <= ALIGN_TOLERANCE) {
            return new double[]{end[0], start[1]};
        }
        return null;
    }

    private static int countCrossings(List<double[][]> polylines, List<String> pairKeys) {
        int count = 0;
        for (int i = 0; i < polylines.size(); i++) {
            for (int j = i + 1; j < polylines.size(); j++) {
                if (pairKeys.get(i).equals(pairKeys.get(j))) {
                    continue;
                }
                if (polylinesCross(polylines.get(i), polylines.get(j))) {
                    count++;
                }
            }
        }
        return count;
    }

    private static boolean polylinesCross(double[][] a, double[][] b) {
        for (int i = 0; i + 1 < a.length; i++) {
            for (int j = 0; j + 1 < b.length; j++) {
                if (segmentsProperlyIntersect(a[i], a[i + 1], b[j], b[j + 1])) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int countEdgeOverlaps(List<double[][]> polylines, List<String> pairKeys,
                                         List<String[]> endpoints) {
        int count = 0;
        for (int i = 0; i < polylines.size(); i++) {
            for (int j = i + 1; j < polylines.size(); j++) {
                if (pairKeys.get(i).equals(pairKeys.get(j))) {
                    continue;
                }
                // 共享端点的两条线（同一针脚扇出）会有一段必然重合的引线，属正常接线，不计入重合。
                if (shareEndpoint(endpoints.get(i), endpoints.get(j))) {
                    continue;
                }
                if (polylinesShareOverlapSegment(polylines.get(i), polylines.get(j))) {
                    count++;
                }
            }
        }
        return count;
    }

    private static boolean shareEndpoint(String[] a, String[] b) {
        return a[0].equals(b[0]) || a[0].equals(b[1]) || a[1].equals(b[0]) || a[1].equals(b[1]);
    }

    private static boolean polylinesShareOverlapSegment(double[][] a, double[][] b) {
        for (int i = 0; i + 1 < a.length; i++) {
            for (int j = 0; j + 1 < b.length; j++) {
                if (segmentsCollinearAndOverlapping(a[i], a[i + 1], b[j], b[j + 1])) {
                    return true;
                }
            }
        }
        return false;
    }

    // ================================================================== 几何原语

    /**
     * 两条线段是否「真交叉」（严格相交）。
     *
     * <p>共端点、共线、擦边一律不算，避免把「同一节点的两条出线」误判为交叉。
     */
    private static boolean segmentsProperlyIntersect(double[] p1, double[] p2, double[] q1, double[] q2) {
        if (segmentLength(p1, p2) < MIN_SEGMENT_LENGTH || segmentLength(q1, q2) < MIN_SEGMENT_LENGTH) {
            return false;
        }
        double d1 = orientation(q1, q2, p1);
        double d2 = orientation(q1, q2, p2);
        double d3 = orientation(p1, p2, q1);
        double d4 = orientation(p1, p2, q2);
        return ((d1 > EPS && d2 < -EPS) || (d1 < -EPS && d2 > EPS))
                && ((d3 > EPS && d4 < -EPS) || (d3 < -EPS && d4 > EPS));
    }

    /** 叉积定向：>0 顺、（≈0）共线。 */
    private static double orientation(double[] a, double[] b, double[] c) {
        return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
    }

    /**
     * 两条线段共线且投影实质重叠（≥ {@link #MIN_OVERLAP_LENGTH}）。
     */
    private static boolean segmentsCollinearAndOverlapping(double[] p1, double[] p2, double[] q1, double[] q2) {
        double length = segmentLength(p1, p2);
        if (length < MIN_OVERLAP_LENGTH) {
            return false;
        }
        double ux = (p2[0] - p1[0]) / length;
        double uy = (p2[1] - p1[1]) / length;
        double secondLength = segmentLength(q1, q2);
        if (secondLength < MIN_OVERLAP_LENGTH) {
            return false;
        }
        // 方向平行（叉积近似 0）
        double cross = ux * ((q2[1] - q1[1]) / secondLength) - uy * ((q2[0] - q1[0]) / secondLength);
        if (Math.abs(cross) > 0.02) {
            return false;
        }
        // 共线：q1 到 p1p2 直线的垂距
        double vx = q1[0] - p1[0];
        double vy = q1[1] - p1[1];
        if (Math.abs(vx * uy - vy * ux) > COLLINEAR_TOLERANCE) {
            return false;
        }
        double a1 = vx * ux + vy * uy;
        double a2 = (q2[0] - p1[0]) * ux + (q2[1] - p1[1]) * uy;
        double low = Math.max(Math.min(a1, a2), 0);
        double high = Math.min(Math.max(a1, a2), length);
        return high - low >= MIN_OVERLAP_LENGTH;
    }

    private static double segmentLength(double[] a, double[] b) {
        return Math.hypot(b[0] - a[0], b[1] - a[1]);
    }

    private static boolean rectsOverlap(X6Node a, X6Node b) {
        double[] sizeA = sizeOf(a);
        double[] sizeB = sizeOf(b);
        double ax = a.position().x();
        double ay = a.position().y();
        double bx = b.position().x();
        double by = b.position().y();
        return ax < bx + sizeB[0] && bx < ax + sizeA[0]
                && ay < by + sizeB[1] && by < ay + sizeA[1];
    }

    // ================================================================== 小工具

    private static Map<String, List<X6PortItem>> portsByGroup(X6Node node) {
        Map<String, List<X6PortItem>> byGroup = new LinkedHashMap<>();
        for (X6PortItem item : node.portItems()) {
            if (item == null) {
                continue;
            }
            byGroup.computeIfAbsent(X6Node.normalizeGroup(item.group()), k -> new ArrayList<>()).add(item);
        }
        return byGroup;
    }

    private static double labelWidth(X6PortItem port) {
        return TextMetrics.maxWidth(LayoutConstants.FONT_PORT_LABEL, port.id(), port.definition());
    }

    private static double[] sizeOf(X6Node node) {
        if (node.size() != null && node.size().width() != null && node.size().height() != null) {
            return new double[]{node.size().width(), node.size().height()};
        }
        return LayoutConstants.sizeOf(node.normalizedShape());
    }

    private static boolean isOnGrid(double value) {
        double remainder = Math.abs(value % LayoutConstants.GRID_STEP);
        return remainder <= GRID_TOLERANCE || Math.abs(remainder - LayoutConstants.GRID_STEP) <= GRID_TOLERANCE;
    }

    private static String nodePairKey(String a, String b) {
        String first = a == null ? "" : a;
        String second = b == null ? "" : b;
        return first.compareTo(second) <= 0 ? first + '\u0000' + second : second + '\u0000' + first;
    }

    private static double round4(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    /** 一行可读摘要，用于日志与预览工具。 */
    public String summary() {
        return String.format(Locale.ROOT,
                "cross=%d bend=%d diag=%d overlap=%d edgeOverlap=%d labelOverlap=%.3f align=%.3f grid=%.3f compact=%.3f",
                crossingCount, bendCount, diagonalSegments, overlapPairs, edgeOverlapPairs,
                labelOverlapRate, alignmentRate, gridSnapRate, compactness);
    }
}
