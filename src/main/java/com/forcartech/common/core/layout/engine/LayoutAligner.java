package com.forcartech.common.core.layout.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 对齐 pass：把「相连节点」的端口锚点对齐到同一根轴，使导线成为**一条直线**（零拐点）。
 *
 * @author zyj
 * @date 2026/9/30
 * @description
 * <p><b>为什么要这一 pass</b>：分层布局只保证「不重叠、少交叉」，节点 x 由层内排布决定，
 * 与父节点端口 x 无关 —— 实测真实图里绝大多数导线两端锚点错开，渲染成 Z 形，
 * 而客户要的是「每个节点相连的导线为直线」。
 *
 * <p><b>2026-10-15 整改（P2 #7，实测驱动）</b>：原实现有三个口径问题，导致真实图
 * （47 节点 / 39 导线）直线率只有 8%：
 * <ul>
 *   <li><b>容差 0.5px 在栅格上不可达</b>：坐标落在 {@link LayoutConstants#GRID_STEP}=8 栅格上，
 *       而锚点 = {@code x + w/(k+1)·(i+1)}，小数部分由节点宽与同侧端口数决定。两端小数部分
 *       不一致时，「精确共线」根本不存在 grid 解 —— 这类导线原实现永远对齐不了。
 *       前端 {@code STRAIGHTEN_TOLERANCE=6} 对 ≤6px 偏移即拉直画直线，所以 6px 才是
 *       「渲染出来是直线」的真实门槛。{@link #ALIGN_TOL} 与前端对齐。</li>
 *   <li><b>判据过宽</b>：原 {@code isAligned} 只要 x 或 y 任一相等就算共线，把
 *       「一竖一横端口、y 恰好相同」也计成直线 —— 那种配置前端必然画折线。改为严格同侧判据。</li>
 *   <li><b>无净收益评估</b>：原实现对齐一根导线就 break，移动可能拆散同一节点的其它导线。
 *       改为按节点全部导线的直线数净增接受。</li>
 * </ul>
 * 同时放开<b>绞接点（无端口）端</b>的对齐：其锚点取节点中心、方向自由，对齐轴由对端端口侧决定
 * （竖口对齐 x / 横口对齐 y）。真实图 44% 的导线挂在绞接点上，原实现直接跳过这批线。
 *
 * <p><b>做法</b>：确定性贪心。按「节点度数升序、id 字典序」处理 —— 叶子（度 1）只挂一条导线，
 * 平移它不会影响任何其它导线，是收益最高、风险最低的动作。
 * <p><b>前提</b>：节点最大度数 ≤ 4。一个节点最多只有上下左右四个侧面可出线，
 * 度 &gt; 4 时必然有导线无法共线；此时贪心会尽量对齐能对齐的那些。
 *
 * <p>纯算术、无随机、无哈希迭代序：同一张图永远得到同一组坐标。
 */
public final class LayoutAligner {

    /**
     * 单次对齐允许的最大位移（px）。
     *
     * <p>2026-10-14：600 → 1500。实测真实图（55 节点 / 54 导线）里被"甩到最右"的节点
     * （如 SP_IPW01 在 x=2072，而它连的模块在 x≈800）需要上千 px 才能拉回，
     * 600 的上限直接把它们判为"本来就很远、不拉"，长线因此一直存在。
     * 放宽后 align 0.204 → 0.241、bend 43 → 41、cross 5 → 4，画布尺寸不变（没有把版面拉散）；
     * 再放宽到 3000 无额外收益，说明上限已不是瓶颈。
     */
    public static final double MAX_SHIFT = 1500;
    /** 迭代轮数上限（每轮至少成功对齐一条导线才继续） */
    public static final int MAX_ROUNDS = 6;

    /**
     * 对齐容差（px）：与前端 {@code STRAIGHTEN_TOLERANCE=6} 同口径。
     *
     * <p>不是 0.5：节点坐标落在 8px 栅格上，锚点小数部分由 {@code w/(k+1)} 决定，
     * 两端小数部分不一致时精确共线无 grid 解（见类注释）。栅格吸附误差最大 4px &lt; 6px，
     * 因此「吸附后仍判直线」对所有可移动的导线都成立，瓶颈只剩重叠/端口换边/净收益。
     */
    public static final double ALIGN_TOL = 6.0;

    /** 小于此位移视为已对齐，不做动作 */
    private static final double MIN_SHIFT = 0.5;

    /** 重叠判定的松弛量（px）：允许恰好相邻，拒绝真实叠字 */
    private static final double OVERLAP_SLACK = 0.5;

    /** 对齐轴：X（竖侧端口对齐 x）/ Y（横侧端口对齐 y）/ EITHER（两端均无端口时任一轴）。 */
    private static final int AXIS_NONE = 0;
    private static final int AXIS_X = 1;
    private static final int AXIS_Y = 2;
    private static final int AXIS_EITHER = 3;

    /**
     * 对齐结果。
     *
     * @param alignedBefore 处理前直线的导线数（严格口径：同侧且共线）
     * @param alignedAfter  处理后直线的导线数
     * @param rounds        实际迭代轮数
     */
    public record Result(int alignedBefore, int alignedAfter, int rounds) {
    }

    /** 锚点 + 出入侧；{@code side=null} 表示绞接点等无端口端（方向自由）。 */
    private record Anchor(double x, double y, String side) {

        boolean verticalSide() {
            return LayoutConstants.GROUP_TOP.equals(side) || LayoutConstants.GROUP_BOTTOM.equals(side);
        }

        boolean horizontalSide() {
            return LayoutConstants.GROUP_LEFT.equals(side) || LayoutConstants.GROUP_RIGHT.equals(side);
        }
    }

    private LayoutAligner() {
    }

    /**
     * 就地调整节点坐标，使尽可能多的导线两端锚点共线。
     *
     * @param nodes    同一连通块内的节点（会被就地修改 x/y）
     * @param wires    块内导线
     * @param reorient 端口重定向回调（几何变化后必须重跑，端口朝向由几何决定）
     */
    public static Result align(List<LayoutNode> nodes, List<LayoutWire> wires, Runnable reorient) {
        Map<String, LayoutNode> nodeById = new LinkedHashMap<>();
        for (LayoutNode node : nodes) {
            nodeById.put(node.getId(), node);
        }

        int before = countStraight(wires, nodeById);
        Map<String, Integer> degree = degreeOf(wires);

        // 叶子优先：度 1 的节点只挂一条线，平移它不会影响别的导线
        List<LayoutNode> order = new ArrayList<>(nodes);
        // 同源绞接点已作为整体横排，逐点平移会拆散等电位短连线；插件桩仍按既有规则独立布局。
        order.removeIf(node -> LayoutConstants.SHAPE_HINGE.equals(node.getShape()) && node.getPluginGroupKey() != null);
        order.sort(Comparator
                .comparingInt((LayoutNode n) -> degree.getOrDefault(n.getId(), 0))
                .thenComparing(LayoutNode::getId));

        int rounds = 0;
        for (int round = 0; round < MAX_ROUNDS; round++) {
            boolean moved = false;
            for (LayoutNode node : order) {
                if (tryAlignNode(node, wires, nodeById, reorient)) {
                    moved = true;
                }
            }
            if (!moved) {
                break;
            }
            rounds++;
        }
        return new Result(before, countStraight(wires, nodeById), rounds);
    }

    // ================================================================== 单个节点

    /**
     * 尝试通过平移一个节点，让它参与的导线变成直线。
     *
     * <p>接受条件（三者同时满足）：
     * <ol>
     *   <li>移动后该节点参与的导线里，直线条数<b>净增</b>（对齐一根、拆散两根的移动会被拒绝）；</li>
     *   <li>移动后不与任何节点重叠；</li>
     *   <li>端口重定向后目标导线仍然共线（端口换边会让对齐失效，此时回滚）。</li>
     * </ol>
     *
     * @return 是否至少成功对一件事做了位移
     */
    private static boolean tryAlignNode(LayoutNode node, List<LayoutWire> wires,
                                        Map<String, LayoutNode> nodeById, Runnable reorient) {
        List<LayoutWire> mine = new ArrayList<>();
        for (LayoutWire wire : wires) {
            if (node.getId().equals(wire.getSourceId()) || node.getId().equals(wire.getTargetId())) {
                mine.add(wire);
            }
        }
        if (mine.isEmpty()) {
            return false;
        }
        int straight = countStraight(mine, nodeById);
        boolean moved = false;
        for (LayoutWire wire : mine) {
            LayoutNode other = otherEnd(wire, node, nodeById);
            if (other == null) {
                continue;
            }
            Anchor a = anchorOf(node, portIdOn(wire, node.getId()));
            Anchor b = anchorOf(other, portIdOn(wire, other.getId()));
            if (a == null || b == null) {
                continue;
            }
            int axis = straightenableAxis(a, b);
            if (axis == AXIS_NONE || isStraight(a, b)) {
                continue;
            }
            // 候选动作：把 node 的锚点搬到 other 的同轴坐标上；双自由端两轴都试（先试位移小的）
            double[][] candidates = axis == AXIS_X
                    ? new double[][]{{b.x - a.x, 0}}
                    : axis == AXIS_Y
                    ? new double[][]{{0, b.y - a.y}}
                    : Math.abs(b.x - a.x) <= Math.abs(b.y - a.y)
                    ? new double[][]{{b.x - a.x, 0}, {0, b.y - a.y}}
                    : new double[][]{{0, b.y - a.y}, {b.x - a.x, 0}};

            for (double[] delta : candidates) {
                if (Math.abs(delta[0]) < MIN_SHIFT && Math.abs(delta[1]) < MIN_SHIFT) {
                    break;
                }
                double limit = Math.max(Math.abs(delta[0]), Math.abs(delta[1]));
                if (limit > MAX_SHIFT) {
                    continue;
                }
                double oldX = node.getX();
                double oldY = node.getY();
                node.setX(snap(oldX + delta[0]));
                node.setY(snap(oldY + delta[1]));
                reorient.run();

                int after = countStraight(mine, nodeById);
                if (after > straight && !overlapsAny(node, nodeById)) {
                    straight = after;
                    moved = true;
                    break;
                }
                node.setX(oldX);
                node.setY(oldY);
                reorient.run();
            }
        }
        return moved;
    }

    // ================================================================== 锚点

    /**
     * 端口锚点。group 决定贴哪条边，沿边位置由 PortGeometry 计算
     * （口径与前端 X6 {@code PORT_GROUPS} 及 {@link LayoutMetrics#anchorOf} 一致）。
     *
     * <p>无端口（绞接点等）取节点中心，侧为 {@code null}（方向自由）——
     * 真实图 44% 的导线挂在绞接点上，跳过它们等于放弃近半批量。
     */
    private static Anchor anchorOf(LayoutNode node, String portId) {
        var anchor = PortGeometry.anchor(node, portId);
        return anchor == null ? null : new Anchor(anchor.x(), anchor.y(), anchor.group());
    }

    /**
     * 该导线能靠「平移一个端点」拉直吗？返回可用的对齐轴。
     *
     * <p>同侧家族才能共线：两端竖口对齐 x、两端横口对齐 y；一竖一横时
     * 任何平移都至少留一个拐点（前端规则①还会强制竖侧先出线），直接判 NONE。
     * 一端无端口（绞接点）时方向自由，轴由对端端口侧决定；两端都自由时任一轴。
     */
    private static int straightenableAxis(Anchor a, Anchor b) {
        boolean aVertical = a.verticalSide();
        boolean bVertical = b.verticalSide();
        boolean aHorizontal = a.horizontalSide();
        boolean bHorizontal = b.horizontalSide();
        if (a.side != null && b.side != null) {
            if (aVertical && bVertical) {
                return AXIS_X;
            }
            if (aHorizontal && bHorizontal) {
                return AXIS_Y;
            }
            return AXIS_NONE;
        }
        if (a.side == null && b.side == null) {
            return AXIS_EITHER;
        }
        Anchor ported = a.side != null ? a : b;
        return ported.verticalSide() ? AXIS_X : AXIS_Y;
    }

    /** 严格直线判据：同侧家族且对应轴共线（≤ {@link #ALIGN_TOL}）。 */
    private static boolean isStraight(Anchor a, Anchor b) {
        int axis = straightenableAxis(a, b);
        if (axis == AXIS_NONE) {
            return false;
        }
        if (axis == AXIS_X || axis == AXIS_EITHER) {
            if (Math.abs(a.x - b.x) <= ALIGN_TOL) {
                return true;
            }
        }
        if (axis == AXIS_Y || axis == AXIS_EITHER) {
            return Math.abs(a.y - b.y) <= ALIGN_TOL;
        }
        return false;
    }

    // ================================================================== 工具

    private static String portIdOn(LayoutWire wire, String nodeId) {
        if (nodeId.equals(wire.getSourceId())) {
            return wire.getSourcePortId();
        }
        if (nodeId.equals(wire.getTargetId())) {
            return wire.getTargetPortId();
        }
        return null;
    }

    private static LayoutNode otherEnd(LayoutWire wire, LayoutNode node, Map<String, LayoutNode> nodeById) {
        if (node.getId().equals(wire.getSourceId())) {
            return nodeById.get(wire.getTargetId());
        }
        if (node.getId().equals(wire.getTargetId())) {
            return nodeById.get(wire.getSourceId());
        }
        return null;
    }

    private static int countStraight(List<LayoutWire> wires, Map<String, LayoutNode> nodeById) {
        int straight = 0;
        for (LayoutWire wire : wires) {
            LayoutNode source = nodeById.get(wire.getSourceId());
            LayoutNode target = nodeById.get(wire.getTargetId());
            if (source == null || target == null || source == target) {
                continue;
            }
            Anchor a = anchorOf(source, wire.getSourcePortId());
            Anchor b = anchorOf(target, wire.getTargetPortId());
            if (a != null && b != null && isStraight(a, b)) {
                straight++;
            }
        }
        return straight;
    }

    private static Map<String, Integer> degreeOf(List<LayoutWire> wires) {
        Map<String, Integer> degree = new HashMap<>();
        for (LayoutWire wire : wires) {
            if (wire.getSourceId() != null && !wire.getSourceId().equals(wire.getTargetId())) {
                degree.merge(wire.getSourceId(), 1, Integer::sum);
            }
            if (wire.getTargetId() != null && !wire.getTargetId().equals(wire.getSourceId())) {
                degree.merge(wire.getTargetId(), 1, Integer::sum);
            }
        }
        return degree;
    }

    /** 移动后的节点是否与其它节点矩形相交（0.5px 松弛：允许恰好相邻，拒绝真实重叠） */
    private static boolean overlapsAny(LayoutNode node, Map<String, LayoutNode> nodeById) {
        for (LayoutNode other : nodeById.values()) {
            if (other == node) {
                continue;
            }
            boolean separated = node.right() <= other.getX() + OVERLAP_SLACK
                    || other.right() <= node.getX() + OVERLAP_SLACK
                    || node.bottom() <= other.getY() + OVERLAP_SLACK
                    || other.bottom() <= node.getY() + OVERLAP_SLACK;
            if (!separated) {
                return true;
            }
        }
        return false;
    }

    private static double snap(double value) {
        return Math.round(value / LayoutConstants.GRID_STEP) * LayoutConstants.GRID_STEP;
    }
}
