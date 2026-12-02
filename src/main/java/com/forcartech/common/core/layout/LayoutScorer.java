package com.forcartech.common.core.layout;

import com.forcartech.common.core.layout.engine.LayoutConstants;
import com.forcartech.model.dto.graph.x6.X6Edge;
import com.forcartech.model.dto.graph.x6.X6Graph;
import com.forcartech.model.dto.graph.x6.X6Label;
import com.forcartech.model.dto.graph.x6.X6LineAttrs;
import com.forcartech.model.dto.graph.x6.X6Node;
import com.forcartech.model.dto.graph.x6.X6PortItem;
import com.forcartech.model.dto.graph.x6.X6Position;
import com.forcartech.model.dto.graph.x6.X6Terminal;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 确定性评分器（设计文档 §3.4）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 把"样式好不好"量化为 0~100 分，作为自审补丁的**采纳闸门**：
 * 只有候选分数严格高于当前分数才会被采纳，避免"越改越差"的随机游走。
 * <p>评分完全由代码规则决定，不依赖模型自评；视觉模型的判定只作建议。
 */
@Component
public class LayoutScorer {

    /** 端口分组正确 */
    private static final int SCORE_PORTS_TOP_BOTTOM = 12;
    /** pinNo 完备 */
    private static final int SCORE_PIN_NO_PRESENT = 12;
    /** definition 两端覆盖 */
    private static final int SCORE_DEFINITION_BOTH = 16;
    /** definition 未混入 labels */
    private static final int SCORE_NO_LABEL_DUP = 8;
    /** 无箭头 */
    private static final int SCORE_NO_ARROW = 8;
    /** 对接插件同组聚拢 */
    private static final int SCORE_GROUPED = 12;
    /** 电源区置顶 */
    private static final int SCORE_POWER_ON_TOP = 8;
    /** 接地区置底 */
    private static final int SCORE_GROUND_AT_BOTTOM = 8;
    /** 端口对齐率满分 */
    private static final int SCORE_ALIGN_MAX = 16;
    /** 每对重叠节点扣分 */
    private static final int PENALTY_PER_OVERLAP = 5;
    /** 每对重合导线扣分 */
    private static final int PENALTY_PER_EDGE_OVERLAP = 3;

    private static final Set<String> ALLOWED_PORT_GROUPS = Set.of("top", "bottom");
    private static final Set<String> PORTLESS_SHAPES = Set.of("circle", "fuse-box");

    /** 电源区（保险丝盒/继电器）shape，SKILL.md 约定：存在电源电路时输出一个 fuse_box 节点 */
    private static final String POWER_SHAPE = "fuse-box";
    /** 接地区 shape */
    private static final String GROUND_SHAPE = "circuit-ground";

    /** 对齐判定容差（px） */
    private static final double ALIGN_TOLERANCE = 0.5;

    /** 电源/接地分层判定容差（px）：同一带内允许的纵向偏差 */
    private static final double BAND_TOLERANCE = 20.0;

    /** 边方向平行判定的叉积容差（约 sin 3°） */
    private static final double PARALLEL_TOLERANCE = 0.052;
    /** 两条"中心连线"垂直距离容差（px），超过即不算共线 */
    private static final double COLLINEAR_TOLERANCE = 15.0;
    /** 投影重叠长度下限（px），低于此值不算重合 */
    private static final double MIN_OVERLAP_LENGTH = 50.0;
    /** 过短的边不参与重合判定 */
    private static final double MIN_EDGE_LENGTH = 30.0;

    /** 各 shape 的默认尺寸，用于重叠检测（与前端 SHAPE_SIZES 对齐） */
    private static final Map<String, double[]> SHAPE_SIZES = Map.of(
            "circuit-component", new double[]{140, 100},
            "circuit-component-incomplete", new double[]{140, 100},
            // 对接插件 11.12×27.912、接地 19.476×6.068、绞接点 8×8：
            // 口径为《节点高度和宽度》文件 mm × 4 单位/mm，与前端 SHAPE_SIZES 保持一致。
            // 尺寸写错会让 overlap / edgeOverlap 打分把桩的实际占位算错，进而失真。
            "circuit-terminal", new double[]{11.12, 27.912},
            "circuit-ground", new double[]{19.476, 6.068},
            "fuse-box", new double[]{200, 104},
            "circle", new double[]{8, 8}
    );

    private static final double[] DEFAULT_SIZE = new double[]{160, 60};

    /**
     * 总分（0 ~ 100）。
     */
    public int score(X6Graph graph) {
        if (graph == null) {
            return 0;
        }
        int score = 0;
        score += rulePortsTopBottom(graph) ? SCORE_PORTS_TOP_BOTTOM : 0;
        score += rulePinNoPresent(graph) ? SCORE_PIN_NO_PRESENT : 0;
        score += ruleDefinitionBoth(graph) ? SCORE_DEFINITION_BOTH : 0;
        score += ruleNoLabelDup(graph) ? SCORE_NO_LABEL_DUP : 0;
        score += ruleNoArrow(graph) ? SCORE_NO_ARROW : 0;
        score += ruleGrouped(graph) ? SCORE_GROUPED : 0;
        score += rulePowerOnTop(graph) ? SCORE_POWER_ON_TOP : 0;
        score += ruleGroundAtBottom(graph) ? SCORE_GROUND_AT_BOTTOM : 0;
        score += alignScore(graph);
        score -= overlapCount(graph) * PENALTY_PER_OVERLAP;
        score -= edgeOverlapCount(graph) * PENALTY_PER_EDGE_OVERLAP;
        return Math.max(score, 0);
    }

    /**
     * 逐条明细，便于日志定位"哪条规则没拿到分"。
     */
    public Map<String, Integer> detail(X6Graph graph) {
        Map<String, Integer> detail = new LinkedHashMap<>();
        detail.put("portsTopBottom", rulePortsTopBottom(graph) ? SCORE_PORTS_TOP_BOTTOM : 0);
        detail.put("pinNoPresent", rulePinNoPresent(graph) ? SCORE_PIN_NO_PRESENT : 0);
        detail.put("definitionBoth", ruleDefinitionBoth(graph) ? SCORE_DEFINITION_BOTH : 0);
        detail.put("noLabelDup", ruleNoLabelDup(graph) ? SCORE_NO_LABEL_DUP : 0);
        detail.put("noArrow", ruleNoArrow(graph) ? SCORE_NO_ARROW : 0);
        detail.put("grouped", ruleGrouped(graph) ? SCORE_GROUPED : 0);
        detail.put("powerOnTop", rulePowerOnTop(graph) ? SCORE_POWER_ON_TOP : 0);
        detail.put("groundAtBottom", ruleGroundAtBottom(graph) ? SCORE_GROUND_AT_BOTTOM : 0);
        detail.put("align", alignScore(graph));
        detail.put("overlapPenalty", -overlapCount(graph) * PENALTY_PER_OVERLAP);
        detail.put("edgeOverlapPenalty", -edgeOverlapCount(graph) * PENALTY_PER_EDGE_OVERLAP);
        detail.put("total", score(graph));
        return detail;
    }

    // ------------------------------------------------------------------ v2 布局质量规则项

    /**
     * 原始布局指标（交叉 / 折弯 / 对角线段 / 重叠 / 标签压线 / 网格吸附率等）。
     *
     * <p>与 {@link #score(X6Graph)} 分开：这些是<b>新口径</b>的几何质量项，供确定性布局的
     * 采纳闸门与回归对比使用。<b>刻意不并入 {@code score()}</b>，以保持 AI 路径（无 coordinates
     * 网格、无 vertices）的评分行为与改动前完全一致。
     */
    public com.forcartech.common.core.layout.engine.LayoutMetrics metrics(X6Graph graph) {
        return com.forcartech.common.core.layout.engine.LayoutMetrics.of(graph);
    }

    /** 中序交叉对数（越小越好）。 */
    public int crossingCount(X6Graph graph) {
        return metrics(graph).crossingCount();
    }

    /** 折弯点数（越小越好）。 */
    public int bendCount(X6Graph graph) {
        return metrics(graph).bendCount();
    }

    /** 对角线段数（正交路由下应为 0）。 */
    public int diagonalSegmentCount(X6Graph graph) {
        return metrics(graph).diagonalSegments();
    }

    /** 网格吸附率（0~1，目标 1）。 */
    public double gridSnapRate(X6Graph graph) {
        return metrics(graph).gridSnapRate();
    }

    /** 同侧端口标签相压比例（0~1，越低越好）。 */
    public double labelOverlapRate(X6Graph graph) {
        return metrics(graph).labelOverlapRate();
    }

    /**
     * 新口径的布局质量罚分（越大越差，不并入 {@link #score(X6Graph)}）。
     *
     * <p>{@code penalty = W_cross·cross + W_bend·bend + W_diag·diag + W_overlap·overlap
     * + W_label·labelOverlap + W_align·(1-align) + W_grid·(1-grid) + W_compact·compact}。
     * 权重取自 {@link com.forcartech.common.core.layout.engine.LayoutConstants}，与
     * {@code LayoutObjective} 同一套口径，避免两处漂移。
     */
    public double layoutPenalty(X6Graph graph) {
        com.forcartech.common.core.layout.engine.LayoutMetrics m =
                com.forcartech.common.core.layout.engine.LayoutMetrics.of(graph);
        return LayoutConstants.W_CROSSING * m.crossingCount()
                + LayoutConstants.W_BEND * m.bendCount()
                + LayoutConstants.W_DIAGONAL * m.diagonalSegments()
                + LayoutConstants.W_OVERLAP * m.overlapPairs()
                + LayoutConstants.W_LABEL_OVERLAP * m.labelOverlapRate()
                + LayoutConstants.W_ALIGN * (1 - m.alignmentRate())
                + LayoutConstants.W_GRID * (1 - m.gridSnapRate())
                + LayoutConstants.W_COMPACT * m.compactness();
    }

    // ------------------------------------------------------------------ 规则

    /** 对接插件连接桩必须全在 top/bottom，且端口非空。 */
    public boolean rulePortsTopBottom(X6Graph graph) {
        for (X6Node node : graph.nodes()) {
            if (node == null || !"circuit-terminal".equals(node.normalizedShape())) {
                continue;
            }
            List<X6PortItem> items = node.portItems();
            if (items.isEmpty()) {
                return false;
            }
            for (X6PortItem item : items) {
                if (item == null || !ALLOWED_PORT_GROUPS.contains(X6Node.normalizeGroup(item.group()))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** 端口 pinNo 完备（pinNo 字段或 id 至少一个非空）。 */
    public boolean rulePinNoPresent(X6Graph graph) {
        for (X6Node node : graph.nodes()) {
            if (node == null || PORTLESS_SHAPES.contains(node.normalizedShape())) {
                continue;
            }
            for (X6PortItem item : node.portItems()) {
                if (item == null || (isBlank(item.pinNo()) && isBlank(item.id()))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** 功能定义允许为空，此项仅检查已指定的端口引用能否解析。 */
    public boolean ruleDefinitionBoth(X6Graph graph) {
        Map<String, X6Node> nodeById = graph.nodeById();
        for (X6Edge edge : graph.edges()) {
            if (edge == null || edge.source() == null || edge.target() == null) {
                return false;
            }
            X6PortItem sourcePort = portOf(nodeById.get(edge.source().cell()), edge.source());
            X6PortItem targetPort = portOf(nodeById.get(edge.target().cell()), edge.target());
            if ((!isBlank(edge.source().port()) && sourcePort == null)
                    || (!isBlank(edge.target().port()) && targetPort == null)) {
                return false;
            }
        }
        return true;
    }

    /** definition 不得混入边标签。 */
    public boolean ruleNoLabelDup(X6Graph graph) {
        Map<String, X6Node> nodeById = graph.nodeById();
        for (X6Edge edge : graph.edges()) {
            if (edge == null) {
                continue;
            }
            X6PortItem sourcePort = edge.source() == null ? null : portOf(nodeById.get(edge.source().cell()), edge.source());
            X6PortItem targetPort = edge.target() == null ? null : portOf(nodeById.get(edge.target().cell()), edge.target());
            List<String> definitions = new ArrayList<>();
            if (sourcePort != null && !isBlank(sourcePort.definition())) {
                definitions.add(sourcePort.definition().trim());
            }
            if (targetPort != null && !isBlank(targetPort.definition())) {
                definitions.add(targetPort.definition().trim());
            }
            if (definitions.isEmpty()) {
                continue;
            }
            for (X6Label label : edge.labels()) {
                String text = label == null ? "" : label.text();
                if (text.isEmpty()) {
                    continue;
                }
                for (String definition : definitions) {
                    if (text.contains(definition)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** 全部导线无箭头。 */
    public boolean ruleNoArrow(X6Graph graph) {
        for (X6Edge edge : graph.edges()) {
            X6LineAttrs line = edge == null || edge.attrs() == null ? null : edge.attrs().line();
            if (line != null && line.hasArrow()) {
                return false;
            }
        }
        return true;
    }

    /** 对接插件同组垂直聚拢、组内 pin 升序（无坐标时视为达标）。 */
    public boolean ruleGrouped(X6Graph graph) {
        return graph.firstGroupingIssue().isEmpty();
    }

    /**
     * 电源区置顶（SKILL.md「顶部电源区」）。
     *
     * <p>以节点顶边 {@code position.y} 比较：所有 {@code fuse-box} 节点不得低于任何其它节点，
     * 允许 {@link #BAND_TOLERANCE} 的同带纵向偏差。
     * <p>无 fuse-box、或节点不带坐标 → 无法判定，视为通过（不惩罚）。
     */
    public boolean rulePowerOnTop(X6Graph graph) {
        List<Double> power = topY(graph, POWER_SHAPE, true);
        List<Double> others = topY(graph, POWER_SHAPE, false);
        if (power.isEmpty() || others.isEmpty()) {
            return true;
        }
        return maxOf(power) <= minOf(others) + BAND_TOLERANCE;
    }

    /**
     * 接地区置底（SKILL.md「底部接地区」）。
     *
     * <p>以节点顶边 {@code position.y} 比较：所有 {@code circuit-ground} 节点不得高于任何其它节点，
     * 允许 {@link #BAND_TOLERANCE} 的同带纵向偏差。
     * <p>无接地节点、或节点不带坐标 → 视为通过。
     */
    public boolean ruleGroundAtBottom(X6Graph graph) {
        List<Double> ground = topY(graph, GROUND_SHAPE, true);
        List<Double> others = topY(graph, GROUND_SHAPE, false);
        if (ground.isEmpty() || others.isEmpty()) {
            return true;
        }
        return minOf(ground) >= maxOf(others) - BAND_TOLERANCE;
    }

    /**
     * 导线重合对数（SKILL.md「尽量避免导线重合」）。
     *
     * <p><b>2026-09-29 升级为真实折线判定</b>：若边带 {@code vertices}（正交折点），则用
     * 「源锚点 → 折点… → 目标锚点」的真实折线判重合；否则退回旧的「源节点中心 → 目标节点中心」
     * 直连段做代理。<b>退回分支与旧实现逐字节一致</b>，因此 AI 路径（不产 vertices）的评分行为不变。
     *
     * <p>同一对节点之间的多条边直接跳过：双色线会输出主边 + 副边两条边，属正常情况。
     */
    public int edgeOverlapCount(X6Graph graph) {
        Map<String, X6Node> nodeById = graph.nodeById();
        List<List<double[][]>> edges = new ArrayList<>();
        List<String> pairKeys = new ArrayList<>();
        for (X6Edge edge : graph.edges()) {
            if (edge == null || edge.source() == null || edge.target() == null) {
                continue;
            }
            List<double[][]> segments = segmentsOf(edge, nodeById);
            if (segments.isEmpty()) {
                continue;
            }
            edges.add(segments);
            pairKeys.add(nodePairKey(edge.source().cell(), edge.target().cell()));
        }
        int count = 0;
        for (int i = 0; i < edges.size(); i++) {
            for (int j = i + 1; j < edges.size(); j++) {
                if (pairKeys.get(i).equals(pairKeys.get(j))) {
                    continue;
                }
                if (shareOverlappingSegment(edges.get(i), edges.get(j))) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * 一条边的几何段集合：有折点用真实折线（锚点 + 折点），无折点退回节点中心直连段。
     */
    private List<double[][]> segmentsOf(X6Edge edge, Map<String, X6Node> nodeById) {
        List<double[][]> segments = new ArrayList<>();
        if (!edge.vertices().isEmpty()) {
            List<double[]> points = new ArrayList<>();
            X6Node sourceNode = nodeById.get(edge.source().cell());
            X6Node targetNode = nodeById.get(edge.target().cell());
            double[] start = anchorOf(sourceNode, edge.source().cell(), edge.source().port());
            double[] end = anchorOf(targetNode, edge.target().cell(), edge.target().port());
            if (start == null || end == null) {
                return segments;
            }
            points.add(start);
            for (X6Position vertex : edge.vertices()) {
                if (vertex != null && vertex.x() != null && vertex.y() != null) {
                    points.add(new double[]{vertex.x(), vertex.y()});
                }
            }
            points.add(end);
            for (int i = 0; i + 1 < points.size(); i++) {
                segments.add(new double[][]{points.get(i), points.get(i + 1)});
            }
            return segments;
        }
        double[] start = centerOf(nodeById.get(edge.source().cell()));
        double[] end = centerOf(nodeById.get(edge.target().cell()));
        if (start != null && end != null) {
            segments.add(new double[][]{start, end});
        }
        return segments;
    }

    private boolean shareOverlappingSegment(List<double[][]> a, List<double[][]> b) {
        for (double[][] first : a) {
            for (double[][] second : b) {
                if (collinearAndOverlapping(first, second)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 端口锚点（group 决定贴哪条边，同侧按序号均分），与前端 X6 {@code PORT_GROUPS} 同源。
     */
    private double[] anchorOf(X6Node node, String cellId, String portId) {
        if (node == null || node.position() == null || !node.position().isPresent()) {
            return null;
        }
        double[] size = sizeOf(node);
        double x = node.position().x();
        double y = node.position().y();
        X6PortItem item = portId == null ? null : node.findPort(portId).orElse(null);
        if (item == null) {
            return new double[]{x + size[0] / 2, y + size[1] / 2};
        }
        String group = X6Node.normalizeGroup(item.group());
        List<X6PortItem> peers = new ArrayList<>();
        for (X6PortItem p : node.portItems()) {
            if (p != null && group.equals(X6Node.normalizeGroup(p.group()))) {
                peers.add(p);
            }
        }
        int index = Math.max(0, peers.indexOf(item));
        double extent = "left".equals(group) || "right".equals(group) ? size[1] : size[0];
        double along = extent / (peers.size() + 1) * (index + 1);
        return switch (group) {
            case "left" -> new double[]{x, y + along};
            case "right" -> new double[]{x + size[0], y + along};
            case "bottom" -> new double[]{x + along, y + size[1]};
            default -> new double[]{x + along, y};
        };
    }

    /** 端口对齐率（0 ~ 10）：端点共享 x 或共享 y 视为对齐。 */
    public int alignScore(X6Graph graph) {
        List<X6Edge> edges = graph.edges();
        if (edges.isEmpty()) {
            return 0;
        }
        Map<String, X6Node> nodeById = graph.nodeById();
        int aligned = 0;
        int measured = 0;
        for (X6Edge edge : edges) {
            if (edge == null || edge.source() == null || edge.target() == null) {
                continue;
            }
            X6Node source = nodeById.get(edge.source().cell());
            X6Node target = nodeById.get(edge.target().cell());
            X6Position sourcePosition = positionOf(source, edge.source());
            X6Position targetPosition = positionOf(target, edge.target());
            if (sourcePosition == null || targetPosition == null) {
                continue;
            }
            measured++;
            if (Math.abs(sourcePosition.x() - targetPosition.x()) <= ALIGN_TOLERANCE
                    || Math.abs(sourcePosition.y() - targetPosition.y()) <= ALIGN_TOLERANCE) {
                aligned++;
            }
        }
        if (measured == 0) {
            return 0;
        }
        return (int) Math.round(SCORE_ALIGN_MAX * (double) aligned / measured);
    }

    /** 重叠节点对数（以各 shape 默认尺寸算矩形相交）。 */
    public int overlapCount(X6Graph graph) {
        List<X6Node> positioned = new ArrayList<>();
        for (X6Node node : graph.nodes()) {
            if (node != null && node.position() != null && node.position().isPresent()) {
                positioned.add(node);
            }
        }
        int count = 0;
        for (int i = 0; i < positioned.size(); i++) {
            for (int j = i + 1; j < positioned.size(); j++) {
                if (overlaps(positioned.get(i), positioned.get(j))) {
                    count++;
                }
            }
        }
        return count;
    }

    private boolean overlaps(X6Node a, X6Node b) {
        double[] sizeA = sizeOf(a);
        double[] sizeB = sizeOf(b);
        double ax = a.position().x();
        double ay = a.position().y();
        double bx = b.position().x();
        double by = b.position().y();
        // 两轴都有交集才算重叠；贴边不算
        boolean xOverlap = ax < bx + sizeB[0] && bx < ax + sizeA[0];
        boolean yOverlap = ay < by + sizeB[1] && by < ay + sizeA[1];
        return xOverlap && yOverlap;
    }

    private double[] sizeOf(X6Node node) {
        return SHAPE_SIZES.getOrDefault(node.normalizedShape().toLowerCase(Locale.ROOT), DEFAULT_SIZE);
    }

    /** 节点中心（左上角 + 半个默认尺寸）；节点无坐标时返回 null。 */
    private double[] centerOf(X6Node node) {
        if (node == null || node.position() == null || !node.position().isPresent()) {
            return null;
        }
        double[] size = sizeOf(node);
        return new double[]{node.position().x() + size[0] / 2, node.position().y() + size[1] / 2};
    }

    /**
     * 节点顶边 y 集合。
     *
     * @param matchShape true 取指定 shape 的节点；false 取"除该 shape 以外"的节点
     */
    private List<Double> topY(X6Graph graph, String shape, boolean matchShape) {
        List<Double> result = new ArrayList<>();
        for (X6Node node : graph.nodes()) {
            if (node == null || node.position() == null || !node.position().isPresent()) {
                continue;
            }
            if (shape.equals(node.normalizedShape()) != matchShape) {
                continue;
            }
            result.add(node.position().y());
        }
        return result;
    }

    /** 无序节点对标识，用于识别"同一对节点之间的多条边"（双色线）。 */
    private static String nodePairKey(String a, String b) {
        String first = a == null ? "" : a;
        String second = b == null ? "" : b;
        return first.compareTo(second) <= 0 ? first + '\u0000' + second : second + '\u0000' + first;
    }

    /**
     * 两条线段是否共线且投影实质重叠。
     *
     * <p>步骤：长度门槛 → 方向平行（单位向量叉积）→ 共线（起点到另一条直线的垂距）→ 投影区间重叠长度。
     */
    private static boolean collinearAndOverlapping(double[][] segment1, double[][] segment2) {
        double[] p1 = segment1[0];
        double[] p2 = segment1[1];
        double dx = p2[0] - p1[0];
        double dy = p2[1] - p1[1];
        double length = Math.hypot(dx, dy);
        if (length < MIN_EDGE_LENGTH) {
            return false;
        }
        double ux = dx / length;
        double uy = dy / length;

        double[] q1 = segment2[0];
        double[] q2 = segment2[1];
        double bx = q2[0] - q1[0];
        double by = q2[1] - q1[1];
        double secondLength = Math.hypot(bx, by);
        if (secondLength < MIN_EDGE_LENGTH) {
            return false;
        }
        if (Math.abs(ux * (by / secondLength) - uy * (bx / secondLength)) > PARALLEL_TOLERANCE) {
            return false;
        }
        double vx = q1[0] - p1[0];
        double vy = q1[1] - p1[1];
        if (Math.abs(vx * uy - vy * ux) > COLLINEAR_TOLERANCE) {
            return false;
        }
        double firstProjection = vx * ux + vy * uy;
        double secondProjection = (q2[0] - p1[0]) * ux + (q2[1] - p1[1]) * uy;
        double low = Math.max(Math.min(firstProjection, secondProjection), 0);
        double high = Math.min(Math.max(firstProjection, secondProjection), length);
        return high - low >= MIN_OVERLAP_LENGTH;
    }

    private static double maxOf(List<Double> values) {
        double max = Double.NEGATIVE_INFINITY;
        for (double value : values) {
            max = Math.max(max, value);
        }
        return max;
    }

    private static double minOf(List<Double> values) {
        double min = Double.POSITIVE_INFINITY;
        for (double value : values) {
            min = Math.min(min, value);
        }
        return min;
    }

    /**
     * 端点坐标：优先取端口自身坐标，缺失时退回节点左上角坐标。
     *
     * <p>端口条目不带坐标（由前端模板生成），因此实际取的是节点坐标；
     * 保留分派逻辑是为了后续后端布局器给出端口级坐标时无需改调用方。
     */
    private X6Position positionOf(X6Node node, X6Terminal terminal) {
        if (terminal == null) {
            return null;
        }
        if (node == null || node.position() == null || !node.position().isPresent()) {
            return null;
        }
        return node.position();
    }

    private X6PortItem portOf(X6Node node, X6Terminal terminal) {
        if (node == null || terminal == null) {
            return null;
        }
        return node.findPort(terminal.port()).orElse(null);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String trimToEmpty(String s) {
        return s == null ? "" : s;
    }
}
