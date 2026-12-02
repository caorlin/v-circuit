package com.forcartech.common.core.layout.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 正交路由：坐标定稿后为每条导线分配正交折点（channel routing）。
 *
 * @author zyj
 * @date 2026/9/29
 * @description
 * <p>没有折点时前端用 {@code router:'orth'} 自行连线，多条导线容易挤进同一条通道、
 * 出现完全重合的横段（用户看到的「线束叠在一起」）。本类按固定规则为每条边产出 0~2 个折点，
 * <b>所有段绝对正交</b>（水平或竖直），并把「与已放置线段共线且投影重叠」的横/竖通道错开，
 * 避免完全重合。
 *
 * <p><b>路线规则</b>（源/目标端口先在竖直侧还是水平侧）：
 * <ul>
 *   <li>两端都在竖直侧（top/bottom，含无端口节点）→ 竖直主向：{@code S→(sx,midY)→(tx,midY)→T}；</li>
 *   <li>两端都在水平侧（left/right）→ 水平主向：{@code S→(midX,sy)→(midX,ty)→T}；</li>
 *   <li>一竖一横 → 一个直角折点：竖侧先出来，{@code S→(sx,ty)→T}（或 {@code S→(tx,sy)→T}）。</li>
 * </ul>
 *
 * <p><b>P1 通道整治</b>（2026-10-15，见《布局优化方向》#4/#5/#6）：候选通道按<b>加权冲突分</b>最小选取，
 * 冲突分 = {@code 压盒×W_BBOX + 共线重叠×W_OVERLAP + 垂直交叉×W_CROSSING}：
 * <ul>
 *   <li><b>避让元件框</b>（{@link #W_BBOX} 最重）：候选段的通道穿过任一元件框记重冲突，
 *       消灭截图里最刺眼的「导线横穿元件」；导线自身两端的元件框除外（端点本就贴在框上）；</li>
 *   <li><b>共线重叠</b>（{@link #W_OVERLAP}）：与已放置段共线且投影实质重叠，权重远高于交叉，
 *       保证「错开重合」的能力不被避让交叉牺牲（{@code edgeOverlapPairs} 不上升）；</li>
 *   <li><b>垂直交叉</b>（{@link #W_CROSSING}）：与已放置段真正交叉（共端点/共线/擦边不算），
 *       权重介于重叠与无障碍之间；判定口径与 {@link LayoutMetrics#segmentsProperlyIntersect} 一致。</li>
 * </ul>
 * <p><b>长边优先</b>：{@link #routeAll} 改按边长降序路由（稳定排序、键升序兜底），
 * 长边通道空间大先占优通道，短边后自适应——channel routing 经典启发式。
 *
 * <p>全程纯算术、无随机、无哈希迭代序，同一输入必得同一结果。
 */
public final class OrthogonalRouter {

    /** 坐标相等/对齐容差（px） */
    private static final double TOL = 0.5;
    /** 判「共线」的垂距容差（px），与度量层保持一致 */
    private static final double COLLINEAR_TOL = 15.0;
    /** 判「实质重叠」的最小投影长度（px），与度量层保持一致 */
    private static final double MIN_OVERLAP_LENGTH = 50.0;
    /** 通道错开步长（px）：取 2×GRID_STEP，保证一步即越过共线容差 */
    private static final double CHANNEL_SPACING = LayoutConstants.GRID_STEP * 2;
    /** 通道候选外推次数上限（含中点本身） */
    private static final int CHANNEL_CANDIDATES = 13;

    // ------------------------------------------------------------------ P1 冲突权重
    /** 定向叉积判零容差（与 {@link LayoutMetrics} 一致） */
    private static final double EPS = 1e-6;
    /** 过短的段不参与交叉判定（px，与 {@link LayoutMetrics} 一致） */
    private static final double MIN_SEGMENT_LENGTH = 1.0;
    /**
     * 候选段穿过元件框（压盒）的权重——最刺眼的问题，权重最高。
     *
     * <p>远高于重叠/交叉，保证「能躲盒就躲盒」；压盒在大图里本就罕见（节点按
     * {@link LayoutConstants#NODE_GAP} 等间距排布），躲盒通常只是平移通道、不引入新重叠。
     */
    private static final int W_BBOX = 1000;
    /** 与已放置段共线实质重叠的权重——{@code edgeOverlapPairs} 必须不上升，故远高于交叉 */
    private static final int W_OVERLAP = 100;
    /** 与已放置段垂直交叉的权重——介于共线重叠与无障碍之间 */
    private static final int W_CROSSING = 10;

    private OrthogonalRouter() {
    }

    /** 折点 / 端点（块内局部坐标，调用方负责加块偏移）。 */
    public record Point(double x, double y) {
    }

    /**
     * 一条待路由导线：两端锚点与所属端口侧，外加全局元件框集合（块内局部坐标）。
     *
     * @param nodeBoxes 元件包围框 {@code [minX,minY,maxX,maxY]}（{@code fuse_box} 容器等由调用方剔除），
     *                  用于避让；可为空 {@link List}（不避让）。同一份列表在所有导线间共享、只读。
     */
    public record Request(String key, Point source, String sourceGroup, Point target, String targetGroup,
                          List<double[]> nodeBoxes) {

        /** 兼容旧五参构造（无避让框，行为退化为「只避让共线重叠」）。 */
        public Request(String key, Point source, String sourceGroup, Point target, String targetGroup) {
            this(key, source, sourceGroup, target, targetGroup, List.of());
        }
    }

    /**
     * 为一批导线计算正交折点。
     *
     * @param requests 待路由导线（键需唯一，用于回填）
     * @return 导线键 → 折点列表（0=直连，1=直角，2=Z 形）；保持输入的键集合
     */
    public static Map<String, List<Point>> routeAll(List<Request> requests) {
        Map<String, List<Point>> result = new LinkedHashMap<>();
        if (requests == null || requests.isEmpty()) {
            return result;
        }
        List<Request> ordered = new ArrayList<>(requests);
        // P1 长边优先：按边长（曼哈顿）降序路由，稳定排序 + 键升序兜底保证确定性。
        // 长边先占优质通道，短边后自适应；reverse() 只反转主序，不影响键升序的次级比较。
        ordered.sort(Comparator.<Request>comparingInt(OrthogonalRouter::edgeLength).reversed()
                .thenComparing(Request::key));
        List<double[]> placed = new ArrayList<>();
        for (Request request : ordered) {
            List<Point> vertices = route(request, placed);
            result.put(request.key(), vertices);
            register(request.source(), vertices, request.target(), placed);
        }
        return result;
    }

    /** 边长（曼哈顿距离，路由工作量的稳健代理）。 */
    private static int edgeLength(Request r) {
        return (int) (Math.abs(r.source().x() - r.target().x()) + Math.abs(r.source().y() - r.target().y()));
    }

    private static List<Point> route(Request request, List<double[]> placed) {
        Point source = request.source();
        Point target = request.target();
        List<double[]> boxes = request.nodeBoxes();
        List<List<Point>> candidates = new ArrayList<>();
        candidates.add(List.of());
        boolean sourceVertical = isVerticalSide(request.sourceGroup());
        boolean targetVertical = isVerticalSide(request.targetGroup());
        double midX = snap((source.x() + target.x()) / 2);
        double midY = snap((source.y() + target.y()) / 2);
        Point exit = exitPoint(source, request.sourceGroup(), target);
        Point entry = exitPoint(target, request.targetGroup(), source);
        candidates.add(List.of(exit, new Point(exit.x(), entry.y()), entry));
        candidates.add(List.of(exit, new Point(entry.x(), exit.y()), entry));
        for (int step = 0; step < CHANNEL_CANDIDATES; step++) {
            double x = midX + signedOffset(step), y = midY + signedOffset(step);
            if (sourceVertical && targetVertical) {
                candidates.add(List.of(new Point(source.x(), y), new Point(target.x(), y)));
            } else if (!sourceVertical && !targetVertical) {
                candidates.add(List.of(new Point(x, source.y()), new Point(x, target.y())));
            }
            candidates.add(List.of(exit, new Point(x, exit.y()), new Point(x, entry.y()), entry));
            candidates.add(List.of(exit, new Point(exit.x(), y), new Point(entry.x(), y), entry));
        }
        // 共线但被设备挡住时，必须允许绕到设备左右/上下，不能因端点共线就穿框直连。
        if (boxes != null) {
            List<Double> xs = new ArrayList<>(), ys = new ArrayList<>();
            for (double[] box : boxes) {
                xs.add(box[0] - CHANNEL_SPACING);
                xs.add(box[2] + CHANNEL_SPACING);
                ys.add(box[1] - CHANNEL_SPACING);
                ys.add(box[3] + CHANNEL_SPACING);
            }
            xs.stream().distinct().sorted(Comparator.comparingDouble(x -> Math.abs(x - midX))).limit(8)
                    .forEach(x -> candidates.add(List.of(exit, new Point(x, exit.y()), new Point(x, entry.y()), entry)));
            ys.stream().distinct().sorted(Comparator.comparingDouble(y -> Math.abs(y - midY))).limit(8)
                    .forEach(y -> candidates.add(List.of(exit, new Point(exit.x(), y), new Point(entry.x(), y), entry)));
        }
        List<Point> best = null;
        double bestCost = Double.POSITIVE_INFINITY;
        for (List<Point> candidate : candidates) {
            List<Point> points = simplify(source, candidate, target);
            if (points.size() < 2 || !outward(source, points.get(1), request.sourceGroup())
                    || !outward(target, points.get(points.size() - 2), request.targetGroup())) continue;
            List<double[]> segments = new ArrayList<>();
            double length = 0;
            boolean orthogonal = true;
            for (int i = 1; i < points.size(); i++) {
                Point a = points.get(i - 1), b = points.get(i);
                if (!near(a.x(), b.x()) && !near(a.y(), b.y())) orthogonal = false;
                segments.add(new double[]{a.x(), a.y(), b.x(), b.y()});
                length += Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y());
            }
            if (!orthogonal) continue;
            double cost = countConflicts(segments, placed, boxes, source, target) * 10000.0
                    + length + (points.size() - 2) * 12;
            if (cost < bestCost) {
                best = points;
                bestCost = cost;
            }
        }
        // 有限候选中的最优合法正交路径；退路也保持出入端口轴向。
        if (best == null) return List.of(exit, new Point(exit.x(), entry.y()), entry);
        return new ArrayList<>(best.subList(1, best.size() - 1));
    }

    private static Point exitPoint(Point point, String side, Point other) {
        if (side == null) {
            return near(point.x(), other.x())
                    ? new Point(point.x(), point.y() + Math.copySign(24, other.y() - point.y()))
                    : new Point(point.x() + Math.copySign(24, other.x() - point.x()), point.y());
        }
        return switch (side) {
            case "top" -> new Point(point.x(), point.y() - 24);
            case "bottom" -> new Point(point.x(), point.y() + 24);
            case "left" -> new Point(point.x() - 24, point.y());
            default -> new Point(point.x() + 24, point.y());
        };
    }

    private static boolean outward(Point from, Point to, String side) {
        if (side == null) return true;
        return switch (side) {
            case "top" -> near(from.x(), to.x()) && to.y() < from.y() - TOL;
            case "bottom" -> near(from.x(), to.x()) && to.y() > from.y() + TOL;
            case "left" -> near(from.y(), to.y()) && to.x() < from.x() - TOL;
            default -> near(from.y(), to.y()) && to.x() > from.x() + TOL;
        };
    }

    /** 合并同向共线段和重复折点，保持真实折弯数量，避免退化零长段干扰评分。 */
    private static List<Point> simplify(Point source, List<Point> vertices, Point target) {
        List<Point> input = new ArrayList<>();
        input.add(source);
        input.addAll(vertices);
        input.add(target);
        List<Point> result = new ArrayList<>();
        for (Point point : input) {
            if (!result.isEmpty() && near(result.getLast().x(), point.x()) && near(result.getLast().y(), point.y())) continue;
            while (result.size() >= 2) {
                Point a = result.get(result.size() - 2), b = result.getLast();
                boolean vertical = near(a.x(), b.x()) && near(b.x(), point.x());
                boolean horizontal = near(a.y(), b.y()) && near(b.y(), point.y());
                if (!vertical && !horizontal) break;
                // 包含往返的共线三点也归并；端点方向检查随后拒绝反向出线的候选。
                result.removeLast();
            }
            result.add(point);
        }
        return result;
    }

    /** 候选通道偏移序列：0, +1, -1, +2, -2, … （乘以通道步长）。 */
    private static double signedOffset(int step) {
        if (step == 0) {
            return 0;
        }
        int magnitude = (step + 1) / 2;
        int sign = (step % 2 == 1) ? 1 : -1;
        return sign * magnitude * CHANNEL_SPACING;
    }

    private static void register(Point source, List<Point> vertices, Point target, List<double[]> placed) {
        List<Point> points = new ArrayList<>();
        points.add(source);
        points.addAll(vertices);
        points.add(target);
        for (int i = 0; i + 1 < points.size(); i++) {
            placed.add(new double[]{points.get(i).x(), points.get(i).y(), points.get(i + 1).x(), points.get(i + 1).y()});
        }
    }

    /**
     * 候选路径的加权冲突分（0 = 无压盒 / 无共线重叠 / 无垂直交叉）。
     *
     * <p>与已放置段逐段比：共线实质重叠计 {@link #W_OVERLAP}，否则真交叉计 {@link #W_CROSSING}；
     * 再对每个元件框（导线自身两端框除外）判通道是否穿过其内部，穿过计 {@link #W_BBOX}。
     */
    private static int countConflicts(List<double[]> candidate, List<double[]> placed,
                                      List<double[]> nodeBoxes, Point source, Point target) {
        int score = 0;
        for (double[] segment : candidate) {
            for (double[] existing : placed) {
                if (collinearOverlap(segment, existing)) {
                    score += W_OVERLAP;
                } else if (segmentsProperlyIntersect(segment, existing)) {
                    score += W_CROSSING;
                }
            }
            if (nodeBoxes != null) {
                for (double[] box : nodeBoxes) {
                    // 导线自身两端的元件框：端点本就贴在框边上，不当障碍
                    if (boxTouchesEndpoint(box, source) || boxTouchesEndpoint(box, target)) {
                        continue;
                    }
                    if (segmentCrossesBoxInterior(segment, box)) {
                        score += W_BBOX;
                    }
                }
            }
        }
        return score;
    }

    /** 元件框是否包含某端点锚点（容差内）——用于识别并排除导线自身两端的框。 */
    private static boolean boxTouchesEndpoint(double[] box, Point p) {
        return p.x() >= box[0] - TOL && p.x() <= box[2] + TOL
                && p.y() >= box[1] - TOL && p.y() <= box[3] + TOL;
    }

    /** 轴对齐段是否穿过元件框<b>内部</b>（擦个边/角不算）。 */
    private static boolean segmentCrossesBoxInterior(double[] seg, double[] box) {
        if (Math.abs(seg[1] - seg[3]) <= TOL) {
            // 水平段：y 需落在框内部纵向范围，且 x 投影与框有实质交叠
            double y = seg[1];
            if (y <= box[1] + TOL || y >= box[3] - TOL) {
                return false;
            }
            return Math.max(seg[0], seg[2]) > box[0] + TOL && Math.min(seg[0], seg[2]) < box[2] - TOL;
        }
        if (Math.abs(seg[0] - seg[2]) > TOL) {
            return false; // 正交路由不会出现斜段
        }
        // 竖直段：x 需落在框内部横向范围，且 y 投影与框有实质交叠
        double x = seg[0];
        if (x <= box[0] + TOL || x >= box[2] - TOL) {
            return false;
        }
        return Math.max(seg[1], seg[3]) > box[1] + TOL && Math.min(seg[1], seg[3]) < box[3] - TOL;
    }

    /**
     * 两条轴对齐线段是否「真交叉」（严格相交）。
     *
     * <p>共端点、共线、擦边一律不算，避免把「同一节点的两条出线」误判为交叉。
     * 口径与 {@link LayoutMetrics} 的同名判定一致（正交路由按本文件惯例自持一份几何原语）。
     * 入参为 {@code [x1,y1,x2,y2]} 段数组（与 {@link #collinearOverlap} 同表示）。
     */
    private static boolean segmentsProperlyIntersect(double[] a, double[] b) {
        if (segLength(a) < MIN_SEGMENT_LENGTH || segLength(b) < MIN_SEGMENT_LENGTH) {
            return false;
        }
        double[] p1 = {a[0], a[1]};
        double[] p2 = {a[2], a[3]};
        double[] q1 = {b[0], b[1]};
        double[] q2 = {b[2], b[3]};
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

    private static double segLength(double[] s) {
        return Math.hypot(s[2] - s[0], s[3] - s[1]);
    }

    /**
     * 两条轴对齐线段是否共线且投影实质重叠（与 {@code LayoutMetrics} 口径一致）。
     */
    private static boolean collinearOverlap(double[] a, double[] b) {
        boolean aHorizontal = Math.abs(a[1] - a[3]) <= TOL;
        boolean bHorizontal = Math.abs(b[1] - b[3]) <= TOL;
        if (aHorizontal != bHorizontal) {
            return false;
        }
        if (aHorizontal) {
            if (Math.abs(a[1] - b[1]) >= COLLINEAR_TOL) {
                return false;
            }
            return overlapLength(a[0], a[2], b[0], b[2]) >= MIN_OVERLAP_LENGTH;
        }
        if (Math.abs(a[0] - b[0]) >= COLLINEAR_TOL) {
            return false;
        }
        return overlapLength(a[1], a[3], b[1], b[3]) >= MIN_OVERLAP_LENGTH;
    }

    private static double overlapLength(double a1, double a2, double b1, double b2) {
        double low = Math.max(Math.min(a1, a2), Math.min(b1, b2));
        double high = Math.min(Math.max(a1, a2), Math.max(b1, b2));
        return high - low;
    }

    /** 竖直侧：{@code top}/{@code bottom}/无端口；水平侧：{@code left}/{@code right}。 */
    private static boolean isVerticalSide(String group) {
        if (group == null) {
            return true;
        }
        return !LayoutConstants.GROUP_LEFT.equals(group) && !LayoutConstants.GROUP_RIGHT.equals(group);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) <= TOL;
    }

    private static double snap(double value) {
        return Math.round(value / LayoutConstants.GRID_STEP) * LayoutConstants.GRID_STEP;
    }
}
