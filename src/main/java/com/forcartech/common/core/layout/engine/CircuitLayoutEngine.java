package com.forcartech.common.core.layout.engine;

import com.forcartech.model.dto.graph.relationship.CircuitGraph;
import com.forcartech.model.dto.graph.x6.X6Edge;
import com.forcartech.model.dto.graph.x6.X6EdgeAttrs;
import com.forcartech.model.dto.graph.x6.X6Graph;
import com.forcartech.model.dto.graph.x6.X6Label;
import com.forcartech.model.dto.graph.x6.X6LabelAttrs;
import com.forcartech.model.dto.graph.x6.X6LabelText;
import com.forcartech.model.dto.graph.x6.X6LineAttrs;
import com.forcartech.model.dto.graph.x6.X6Node;
import com.forcartech.model.dto.graph.x6.X6Position;
import com.forcartech.model.dto.graph.x6.X6Terminal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 确定性布局引擎：给定连接关系，直接算出 AntV X6 图数据（含坐标与样式）。
 *
 * @author zyj
 * @date 2026/9/16
 * @description
 * <p><b>为什么要有这个类</b>：坐标是纯几何问题，模型既不擅长也不需要参与。
 * 把坐标收归后端后，出图不再依赖模型稳定性 —— 超时、限流、输出围栏、格式跑偏
 * 都不会影响出图，成本也从 N 次模型调用降到 0。
 *
 * <p><b>八步流水线</b>：
 * <ol>
 *   <li>{@link LayoutNormalizer 归一化}：补建节点、拆分绞接点、生成端口、求解端口分组；</li>
 *   <li>连通分量切分：互不相连的流程各自成块；</li>
 *   <li>语义定带：电源→首带、元件→中带、接地→末带（<b>「电源置顶 / 接地置底」由算法保证</b>）；</li>
 *   <li>带内分层：以带内 BFS 距离定层，权重 {@link LayoutConstants#BAND_RANK_WEIGHT} 保证带序优先；</li>
 *   <li>层内排序：重心法降交叉，初始顺序取 id 字典序、固定迭代轮数 → 结果可复现；</li>
 *   <li>坐标分配：层内水平排布 + 向邻居中线对齐 + 层间垂直居中；</li>
 *   <li>端口定向：按实际坐标把端口重新分到 top/bottom，保证同一条导线两端方向相反；</li>
 *   <li>块间打包：各块独立布局后按行摆放，超宽换行。</li>
 * </ol>
 *
 * <p><b>确定性承诺</b>：不使用随机数、不依赖哈希迭代顺序（所有集合取 {@code Linked*} / {@code Tree*}
 * 或显式排序）。同一份输入永远产出逐字节相同的 JSON。
 *
 * <p><b>尺寸由本引擎决定并下发</b>：元件方框不再是写死的 140×60 ——
 * 端口在一条边上是按 {@code width/(k+1)} 均分摆放的，挂得多了框内定义文字必然相压。
 * 因此每个块在落完坐标、端口朝向确定后，由 {@link NodeAutoSizer} 按框内文字实际宽度撑宽，
 * 再重算一次坐标（朝向只依赖 y，而 y 与宽度无关，故不会来回震荡），
 * 最终把宽高写进 {@code nodes[].size}。前端 {@code item.size} 优先于内置 {@code SHAPE_SIZES}，
 * 保证「后端算坐标的尺寸」与「前端渲染的尺寸」是同一个值。
 */
@Component
@Slf4j
public class CircuitLayoutEngine {

    /**
     * pt → 画布单位：画布 1 单位 = 0.25mm（{@code LayoutConstants} 的 4 单位/mm），
     * 1pt = 25.4/72 mm，故 1pt ≈ 1.411 单位。
     *
     * <p>图形规范里的线宽按 **pt** 计量（1.2.1(1)「导线用粗实线，主色 3pt、条纹色 0.8pt」），
     * 直接写 3 / 0.8 只会画成 0.75mm / 0.2mm（2.13pt / 0.57pt）—— 出图比规范细一圈。
     */
    private static final double PT_TO_UNIT = (25.4 / 72) * 4;

    /** 单色线宽（与双色线外径一致，标准 1.2.1(1)：主色 3pt） */
    private static final double STROKE_SINGLE = 3 * PT_TO_UNIT;
    /** 双色线主边线宽（外层色，3pt） */
    private static final double STROKE_DUAL_MAIN = 3 * PT_TO_UNIT;
    /** 双色线副边线宽（内层色 / 条纹色 0.8pt） */
    private static final double STROKE_DUAL_SUB = 0.8 * PT_TO_UNIT;
    /**
     * 绞接点串联线（同一绞接点拆出的多个圆点之间的等电位连接）线宽与颜色。
     *
     * <p>2026-10-10 起与<b>双色线内径</b>一致（0.8pt）：细线，观感上不抢真实导线。
     * 可见性不靠加粗 —— 前端会把这条边抬到最顶层（{@code raiseSerialLinks} 抬 zIndex），
     * 且加载时会按项目标准的「内径」重算这条线的宽度，叠加后仍可辨认。
     * 颜色保持灰色（与彩色导线区分，表明它只是等电位连接、不是一根实际导线）。
     */
    private static final double STROKE_SERIAL = 0.8 * PT_TO_UNIT;
    private static final String COLOR_SERIAL = "#999999";

    /** 边标签位置（线中点） */
    private static final double LABEL_POSITION = 0.5;

    private final LayoutNormalizer normalizer = new LayoutNormalizer();

    /**
     * 端口排序（①）生效的最小同侧端口数。
     *
     * <p>取 3 是结构性判据而不是调参：同侧 1 个端口无排序可言；2 个端口交换只是二选一，
     * 与对齐 pass 抢同一次机会（实测 cross 降 5 的同时 align 掉 0.03，得不偿失）；
     * 同侧 ≥3 个端口时「按对端重心展开」才稳定地减少穿插（宽元件、电源束都落在这档）。
     */
    private static final int MIN_PORTS_TO_REORDER = 2;

    /**
     * 端口定向的「等高档」容差（px）：|dy| 小于它视为同层等高，元件端口统一走 bottom。
     *
     * <p>取 0.5 与全仓坐标比较容差一致（{@code OrthogonalRouter.TOL}、度量层同值）——
     * 这不是调参，而是「浮点相等」的判定阈值：层内节点 y 相同，中心差正是 0。
     */
    private static final double TIE_TOLERANCE = 0.5;

    /**
     * 布局结果。
     *
     * @param graph  可直接落库的 X6 图数据
     * @param input  归一化产物（含 warnings），用于日志与排查
     */
    public record LayoutResult(X6Graph graph, LayoutInput input) {
    }

    /**
     * 布局选项（v2 + 回退开关）。
     *
     * @param orthogonalVertices 是否为正交路由产出折点（{@code X6Edge.vertices}）；
     *                           关闭后前端回退到自身 {@code router:'orth'}，行为与改动前一致
     * @param objectiveSearch    是否启用目标函数局部搜索
     *
     * @author zyj
     * @date 2026/9/29
     * @description {@link #CONSERVATIVE} 供服务层「守门」在 v2 几何异常时回退使用：
     * 关闭折点产出，只保留栅格量化与尺寸联动间距，保证任何情况下都能出图。
     */
    public record LayoutOptions(boolean orthogonalVertices, boolean objectiveSearch) {

        /** 默认：真实针脚评分 + 联合对齐 + 正交通道，前端使用同一组针脚位置和折点。 */
        public static final LayoutOptions DEFAULT = new LayoutOptions(true, true);

        /**
         * 保守：关闭目标函数局部搜索（仍保留栅格量化与节点对齐）。
         *
         * <p>供服务层「守门」在几何异常时回退使用 —— 少一层搜索就少一处不确定性，
         * 任何情况下都能出图。
         */
        public static final LayoutOptions CONSERVATIVE = new LayoutOptions(false, false);
    }

    /**
     * 执行布局。
     *
     * @param circuitGraph 后端拼装的连接关系
     * @return X6 图数据；输入为空时返回空图（不抛异常）
     */
    public X6Graph layout(CircuitGraph circuitGraph) {
        return layoutWithReport(circuitGraph).graph();
    }

    /**
     * 执行布局并保留中间产物与告警。
     *
     * <p>等价于 {@link #layoutWithReport(CircuitGraph, Map)} 传入空覆盖表。
     */
    public LayoutResult layoutWithReport(CircuitGraph circuitGraph) {
        return layoutWithReport(circuitGraph, Map.of());
    }

    /**
     * 执行布局并保留中间产物与告警，允许传入「用户手拖的尺寸覆盖表」。
     *
     * <p>覆盖表由调用方从已保存的画布 JSON 解析（见 {@code CircuitWiresServiceImpl}），
     * 键是 X6 节点 id，值是 {@code [width, height]}。引擎算出的尺寸只是初值，
     * 出现在表里（说明用户显式拖动手调过）的节点会保留其尺寸。
     * 空表时与 {@link #layoutWithReport(CircuitGraph)} 行为完全一致。
     *
     * @param circuitGraph 后端拼装的连接关系
     * @param manualSizes  节点 id → {@code [width, height]}；可为空或 null
     */
    public LayoutResult layoutWithReport(CircuitGraph circuitGraph, Map<String, double[]> manualSizes) {
        return layoutWithReport(circuitGraph, manualSizes, LayoutOptions.DEFAULT);
    }

    /**
     * 执行布局（带选项）。
     *
     * @param circuitGraph 后端拼装的连接关系
     * @param manualSizes  节点 id → {@code [width, height]}；可为空或 null
     * @param options      布局选项（正交折点 / 目标搜索开关）；null 视为 {@link LayoutOptions#DEFAULT}
     */
    public LayoutResult layoutWithReport(CircuitGraph circuitGraph, Map<String, double[]> manualSizes,
                                         LayoutOptions options) {
        LayoutOptions effective = options == null ? LayoutOptions.DEFAULT : options;
        LayoutInput input = normalizer.normalize(circuitGraph);
        for (String warning : input.warnings()) {
            log.warn("布局输入告警: {}", warning);
        }
        if (input.isEmpty()) {
            log.warn("布局输入为空，返回空图");
            return new LayoutResult(new X6Graph(List.of(), List.of(), X6Graph.LAYOUT_DETERMINISTIC),
                    input);
        }

        List<List<LayoutNode>> blocks = splitIntoBlocks(input);
        log.info("布局开始: 节点数={}, 导线数={}, 连通块数={}", input.nodes().size(), input.wires().size(), blocks.size());

        List<X6Node> outNodes = new ArrayList<>();
        List<X6Edge> outEdges = new ArrayList<>();

        // 先布完全部块再打包：块间 shelf 排序需要块高（布局后才知道），且块之间没有导线
        // （分块是连通分量），布局顺序与打包顺序解耦不会改变任何一块的内部几何。
        List<BlockResult> blockResults = new ArrayList<>();
        for (List<LayoutNode> block : blocks) {
            blockResults.add(layoutBlock(block, input.wires(), manualSizes, effective));
        }
        // P2 #8：shelf 打包按块高降序（稳定排序，块高相同保持种子序 → 确定性）。
        // 原实现按种子序（节点表顺序，任意）打包，等高块散落各行形成锯齿留白；
        // 降序后每行块高接近，画布面积显著下降（compactness 防劣化方向的正面项）。
        blockResults.sort(Comparator.comparingDouble(BlockResult::height).reversed());

        double cursorX = LayoutConstants.BEGIN_X;
        double cursorY = LayoutConstants.BEGIN_Y;
        double rowHeight = 0;

        for (BlockResult blockResult : blockResults) {
            // 块间 shelf 打包：横向排开，超出阈值换行
            if (cursorX > LayoutConstants.BEGIN_X
                    && cursorX + blockResult.width() > LayoutConstants.BLOCK_ROW_WIDTH) {
                cursorX = LayoutConstants.BEGIN_X;
                cursorY += rowHeight + LayoutConstants.BLOCK_GAP_Y;
                rowHeight = 0;
            }
            emit(blockResult, cursorX, cursorY, outNodes, outEdges, effective, input.vehicleModelId());
            cursorX += blockResult.width() + LayoutConstants.BLOCK_GAP_X;
            rowHeight = Math.max(rowHeight, blockResult.height());
        }

        // 端口定向复检：必须在 refinePortGroups 之后做——此时端口朝向由最终几何决定，
        // 若仍「两端同侧」，说明该导线在正交布线下必然斜折（环网或同层回连）。
        int bentWires = countBentWires(input.wires(), indexNodes(input.nodes()));
        if (bentWires > 0) {
            log.warn("端口定向复检: {} 条导线两端端口同侧，正交连线会出现斜折", bentWires);
        }

        log.info("布局完成: 输出节点={}, 输出边={}", outNodes.size(), outEdges.size());
        // v2 坐标契约：layout 值保持 'deterministic'（前端据此原样采用），用 layoutVersion 表达新契约。
        X6Graph graph = new X6Graph(outNodes, outEdges, X6Graph.LAYOUT_DETERMINISTIC,
                X6Graph.LayoutVersion.CURRENT);
        log.info("布局指标: {}", LayoutMetrics.of(graph).summary());
        return new LayoutResult(graph, input);
    }

    /**
     * 统计最终仍「两端端口同侧」的导线条数（仅用于告警，不阻断出图）。
     */
    private int countBentWires(List<LayoutWire> wires, Map<String, LayoutNode> nodeById) {
        int bent = 0;
        for (LayoutWire wire : wires) {
            String source = groupOf(nodeById, wire.getSourceId(), wire.getSourcePortId());
            String target = groupOf(nodeById, wire.getTargetId(), wire.getTargetPortId());
            if (source != null && source.equals(target)) {
                bent++;
            }
        }
        return bent;
    }

    private static String groupOf(Map<String, LayoutNode> nodeById, String nodeId, String portId) {
        LayoutNode node = nodeById.get(nodeId);
        if (node == null) {
            return null;
        }
        return node.findPort(portId).map(LayoutNode.Port::getGroup).orElse(null);
    }

    // ================================================================== 分块

    /**
     * 按连通分量分块。
     *
     * <p>用节点列表顺序作为种子顺序（而非哈希序），保证块顺序可复现。
     */
    private List<List<LayoutNode>> splitIntoBlocks(LayoutInput input) {
        Map<String, LayoutNode> nodeById = indexNodes(input.nodes());
        Map<String, Set<String>> adjacency = buildAdjacency(input.wires());
        linkPluginGroups(input.nodes(), adjacency);

        Set<String> visited = new LinkedHashSet<>();
        List<List<LayoutNode>> blocks = new ArrayList<>();
        for (LayoutNode node : input.nodes()) {
            if (!visited.add(node.getId())) {
                continue;
            }
            List<LayoutNode> block = new ArrayList<>();
            Deque<String> queue = new ArrayDeque<>();
            queue.add(node.getId());
            while (!queue.isEmpty()) {
                String current = queue.poll();
                LayoutNode current0 = nodeById.get(current);
                if (current0 != null) {
                    block.add(current0);
                }
                for (String neighbour : adjacency.getOrDefault(current, Set.of())) {
                    if (visited.add(neighbour)) {
                        queue.add(neighbour);
                    }
                }
            }
            blocks.add(block);
        }
        return blocks;
    }

    // ================================================================== 单块布局

    /**
     * 块布局结果：块内节点（坐标已归一化到 0,0 起）与块内边。
     */
    private record BlockResult(List<LayoutNode> nodes, List<LayoutWire> wires, double width, double height) {
    }

    private BlockResult layoutBlock(List<LayoutNode> block, List<LayoutWire> allWires,
                                    Map<String, double[]> manualSizes, LayoutOptions options) {
        Map<String, LayoutNode> nodeById = indexNodes(block);
        List<LayoutWire> internalWires = new ArrayList<>();
        for (LayoutWire wire : allWires) {
            if (nodeById.containsKey(wire.getSourceId()) && nodeById.containsKey(wire.getTargetId())) {
                internalWires.add(wire);
            }
        }

        // 两遍几何计算，因为「宽度」与「端口朝向」互为前提：
        // 撑宽要知道一条边上挂几个端口 → 要知道朝向；朝向由 refinePortGroups 按实际几何定 → 要先有坐标。
        // 打破循环的依据：refinePortGroups 的纵向定向只依赖 y（层号与层高决定），横向定向只依赖层号
        // （带内 BFS，与宽度无关），因此第一遍（基线尺寸）算出的朝向就是最终朝向，第二遍不会让尺寸再变。
        computeGeometry(block, internalWires, new LayoutOptions(options.orthogonalVertices(), false));
        NodeAutoSizer.apply(block);
        NodeAutoSizer.applyConnected(block, internalWires);
        // 套用「用户手拖的尺寸」：必须在 apply 之后、第二遍 computeGeometry 之前 ——
        // 手拖宽度由此参与端口锚点重分布，且不会被自动尺寸覆盖回去。空表时为 no-op。
        NodeAutoSizer.applyManual(block, manualSizes);
        computeGeometry(block, internalWires, options);

        List<X6Position> routePoints = options.orthogonalVertices()
                ? LayoutQuality.routes(block, internalWires).values().stream().flatMap(List::stream).toList()
                : List.of();
        double minX = routePoints.stream().mapToDouble(X6Position::x).min().orElse(0);
        double minY = routePoints.stream().mapToDouble(X6Position::y).min().orElse(0);
        double shiftX = snapUp(Math.max(0, -minX)), shiftY = snapUp(Math.max(0, -minY));
        // 绕行通道也属于连通块的占位范围，打包时避免负坐标和相邻块的走线互相侵入。
        block.forEach(node -> {
            node.setX(node.getX() + shiftX);
            node.setY(node.getY() + shiftY);
        });
        double width = 0;
        double height = 0;
        for (LayoutNode node : block) {
            width = Math.max(width, node.right());
            height = Math.max(height, node.bottom());
        }
        for (X6Position point : routePoints) {
            width = Math.max(width, point.x() + shiftX);
            height = Math.max(height, point.y() + shiftY);
        }
        return new BlockResult(block, internalWires, width, height);
    }

    /**
     * 一次完整几何计算：单元合并 → 分层 → 层内排序 → 落坐标 → 展开 → 归一化 → 端口定向。
     *
     * <p>被 {@link #layoutBlock} 调用两次（撑宽前 / 撑宽后），传入的都是同一批可变对象，
     * 第二次会就地覆盖第一次写下的坐标。
     */
    private void computeGeometry(List<LayoutNode> block, List<LayoutWire> internalWires, LayoutOptions options) {
        // 尺寸调整后会重算第二遍，上一遍的本地针脚位置不能带入新尺寸。
        block.forEach(node -> node.getPorts().forEach(port -> port.setAlong(null)));
        Map<String, LayoutNode> nodeById = indexNodes(block);
        // 单元：普通节点各自成单元，同一对接插件的连接桩合并为一个单元
        List<Unit> units = buildUnits(block);
        Map<String, Unit> unitByNodeId = new HashMap<>();
        Map<String, Unit> unitById = new LinkedHashMap<>();
        for (Unit unit : units) {
            unitById.put(unit.id, unit);
            for (LayoutNode member : unit.members) {
                unitByNodeId.put(member.getId(), unit);
            }
        }
        List<EdgeRef> refs = buildEdgeRefs(internalWires, unitByNodeId);

        assignRanks(units, refs);
        List<List<Unit>> layers = orderLayers(units, refs);
        placeCoordinates(layers, refs, unitById);
        expandUnits(units);

        normalizeToOrigin(block);
        refinePortGroups(block, internalWires, nodeById);
        // 先按对端实际针脚排序，再联合对齐；生成后前端保留顺序和 args，避免重排破坏对齐。
        orderPortsByNeighbour(block, internalWires, nodeById);
        // 对齐 pass：平移节点让「相连节点」的端口锚点共轴 → 导线成为一条直线（零拐点）。
        // 必须放在 refinePortGroups 与端口排序之后：端口朝向由几何决定，而移动坐标会改变几何，
        // 因此每接受一次位移都要重跑端口定向（由回调传入）。
        LayoutAligner.Result align = LayoutAligner.align(block, internalWires,
                () -> refinePortGroups(block, internalWires, nodeById));
        log.debug("对齐 pass: 直线导线 {} -> {} (轮数={})",
                align.alignedBefore(), align.alignedAfter(), align.rounds());
        if (options.objectiveSearch()) {
            LayoutQuality.Quality quality = PinLayoutOptimizer.optimize(block, internalWires);
            log.debug("联合布局: score={}, length={}, area={}", quality.score(), quality.wireLength(), quality.area());
        }
        // 联合对齐可向左平移，打包前重新归一化，防止相邻连通块重叠。
        normalizeToOrigin(block);
    }

    private Map<String, LayoutNode> indexNodes(List<LayoutNode> nodes) {
        Map<String, LayoutNode> map = new LinkedHashMap<>();
        for (LayoutNode node : nodes) {
            map.put(node.getId(), node);
        }
        return map;
    }

    /**
     * 节点级邻接表（用于连通分量切分）。用 {@link TreeSet} 保证遍历顺序可复现。
     */
    private Map<String, Set<String>> buildAdjacency(List<LayoutWire> wires) {
        Map<String, Set<String>> adjacency = new HashMap<>();
        for (LayoutWire wire : wires) {
            String source = wire.getSourceId();
            String target = wire.getTargetId();
            if (source == null || target == null || source.equals(target)) {
                continue;
            }
            adjacency.computeIfAbsent(source, k -> new TreeSet<>()).add(target);
            adjacency.computeIfAbsent(target, k -> new TreeSet<>()).add(source);
        }
        return adjacency;
    }

    /**
     * 把同一对接插件的连接桩在分块图上串起来。
     *
     * <p>为什么必须这么做：同一插件的桩各自接不同的元件，彼此之间没有导线，
     * 按纯拓扑切分会被分进不同的连通块 → 落到不同的布局区域 → <b>永远无法垂直聚拢</b>，
     * rule 7 必然失败（这是实测踩到的问题，不是理论风险）。
     * <p>这里只影响「分块」，不参与分层与坐标计算，因此不会给图引入虚假的上下游关系。
     */
    private void linkPluginGroups(List<LayoutNode> nodes, Map<String, Set<String>> adjacency) {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (LayoutNode node : nodes) {
            if (node.getPluginGroupKey() != null) {
                groups.computeIfAbsent(node.getPluginGroupKey(), k -> new ArrayList<>()).add(node.getId());
            }
        }
        for (List<String> ids : groups.values()) {
            ids.sort(Comparator.naturalOrder());
            for (int i = 1; i < ids.size(); i++) {
                adjacency.computeIfAbsent(ids.get(i - 1), k -> new TreeSet<>()).add(ids.get(i));
                adjacency.computeIfAbsent(ids.get(i), k -> new TreeSet<>()).add(ids.get(i - 1));
            }
        }
    }

    // ================================================================== 单元

    /**
     * 布局单元：绝大多数节点是一对一；只有同一绞接点（nodeNo 相同）按 pin 拆分出的多个圆点
     * 合成一个单元、同一行横排（按 pin 升序从左到右），让它们之间的等电位串联线保持短横线
     * （参考图：同编号的绞接点骑在同一根横线上）。
     *
     * <p>对接插件的每个 pin 桩**不合并**：它们各自只挂一根导线，独立参与重心排序即可贴到
     * 导线端点旁；强行聚拢成一列会拉出上千 px 的天梯（2026-09-16 实测 1744px），
     * 改成一行又变成 2000px 的长条，两者都把设备整体压到画布底部。
     */
    private static final class Unit {

        private final String id;
        private final List<LayoutNode> members = new ArrayList<>();
        private double width;
        private double height;
        /** 成员之间的水平排列间距（只有绞接点圆点组会有多成员） */
        private double gap;
        /** true = 成员水平并排（绞接点圆点组） */
        private boolean horizontal;
        private double x;
        private double y;
        private int rank;

        private Unit(String id) {
            this.id = id;
        }

        private double centerX() {
            return x + width / 2;
        }
    }

    private List<Unit> buildUnits(List<LayoutNode> nodes) {
        List<Unit> units = new ArrayList<>();
        Map<String, Unit> hingeUnits = new LinkedHashMap<>();
        for (LayoutNode node : nodes) {
            String groupKey = node.getPluginGroupKey();
            // 只有绞接点拆分出的圆点合并成一个单元：圆点是等电位同一点，必须紧挨着，
            // 否则串联线会横贯整图。对接插件的每个 pin 桩独立成单元，由重心法贴到各自导线端点旁。
            if (groupKey == null || !LayoutConstants.SHAPE_HINGE.equals(node.getShape())) {
                Unit unit = new Unit(node.getId());
                unit.members.add(node);
                units.add(unit);
                continue;
            }
            Unit unit = hingeUnits.get(groupKey);
            if (unit == null) {
                unit = new Unit(groupKey);
                hingeUnits.put(groupKey, unit);
                units.add(unit);
            }
            unit.members.add(node);
        }

        for (Unit unit : units) {
            // 圆点组内按 pin（实例序号）升序；其余情况退化为 id 字典序（保持确定性）
            unit.members.sort(Comparator
                    .comparingInt((LayoutNode n) -> n.getPluginPin() == null ? Integer.MAX_VALUE : n.getPluginPin())
                    .thenComparing(LayoutNode::getId));
            // 多成员单元只可能是绞接点圆点组：横排一行，串联线是短横线
            unit.horizontal = unit.members.size() > 1;
            unit.gap = unit.horizontal
                    ? hingeRowGap(unit.members)
                    : LayoutConstants.HINGE_STACK_GAP;
            if (unit.horizontal) {
                unit.width = (unit.members.size() - 1) * unit.gap + unit.members.get(0).getWidth();
                unit.height = unit.members.stream().mapToDouble(LayoutNode::getHeight).max()
                        .orElse(LayoutConstants.H_COMPONENT);
            } else {
                unit.width = unit.members.get(0).getWidth();
                unit.height = unit.members.get(0).getHeight();
            }
        }
        return units;
    }

    /**
     * 绞接点圆点行的净间距：圆点右侧要放得下这一行的绞接点编号。
     *
     * <p>拆分出的每个圆点都在右边标注**同一个**原编号（如 {@code SP_DTIP02A1}），
     * 编号起点固定在圆点框左缘 +{@link LayoutConstants#HINGE_LABEL_OFFSET}，
     * 因此相邻圆点之间的净空必须 ≥ {@code 偏移 + 编号宽 + 留白}，否则编号尾段会被
     * 下一个圆点压住（用户报的「绞接点的文字被遮挡」）。
     *
     * <p>宽度估算走 {@link TextMetrics}（与前端 {@code textWidth()} 同源），字号与前端一致，
     * 不依赖本机字体，保持确定性。
     */
    private static double hingeRowGap(List<LayoutNode> members) {
        double labelWidth = 0;
        for (LayoutNode member : members) {
            labelWidth = Math.max(labelWidth, TextMetrics.width(member.getLabel(), LayoutConstants.FONT_HINGE_LABEL));
        }
        double needed = LayoutConstants.HINGE_LABEL_OFFSET + labelWidth + LayoutConstants.HINGE_LABEL_PADDING;
        return Math.max(LayoutConstants.HINGE_STACK_GAP, needed);
    }

    /**
     * 单元层面的边（自环与单元内边剔除）。
     */
    private record EdgeRef(String a, String b) {
    }

    private List<EdgeRef> buildEdgeRefs(List<LayoutWire> wires, Map<String, Unit> unitByNodeId) {
        List<EdgeRef> refs = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (LayoutWire wire : wires) {
            Unit source = unitByNodeId.get(wire.getSourceId());
            Unit target = unitByNodeId.get(wire.getTargetId());
            if (source == null || target == null || source == target) {
                continue;
            }
            String key = source.id.compareTo(target.id) <= 0
                    ? source.id + "~" + target.id
                    : target.id + "~" + source.id;
            if (seen.add(key)) {
                refs.add(new EdgeRef(source.id, target.id));
            }
        }
        return refs;
    }

    // ================================================================== 分层

    /**
     * 为单元分配层号。
     *
     * <p>{@code rank = 语义带 × 1000 + 带内 BFS 距离}：权重远大于任何可能的带内层数，
     * 因此「接地节点一定排在所有信号节点之下」是算术结论，不依赖调参。
     * <p>BFS 源：优先首带（电源区）单元；图中没有电源类节点时退化为
     * 「度数最小、id 字典序最小」的单元作为伪源，保证任何图都能分层。
     */
    private void assignRanks(List<Unit> units, List<EdgeRef> refs) {
        Map<String, Set<String>> adjacency = new HashMap<>();
        Map<String, Integer> degree = new HashMap<>();
        for (EdgeRef ref : refs) {
            adjacency.computeIfAbsent(ref.a(), k -> new TreeSet<>()).add(ref.b());
            adjacency.computeIfAbsent(ref.b(), k -> new TreeSet<>()).add(ref.a());
            degree.merge(ref.a(), 1, Integer::sum);
            degree.merge(ref.b(), 1, Integer::sum);
        }

        Map<String, Unit> unitById = new LinkedHashMap<>();
        for (Unit unit : units) {
            unitById.put(unit.id, unit);
        }

        Deque<String> queue = new ArrayDeque<>();
        Map<String, Integer> distance = new HashMap<>();
        for (Unit unit : units) {
            if (bandOf(unit) == LayoutConstants.BAND_POWER) {
                distance.put(unit.id, 0);
                queue.add(unit.id);
            }
        }
        spreadDistance(queue, distance, adjacency);

        // 块内单元图可能不连通：星形结构（一个设备 + 各自的单线桩）之间只靠插件组键的
        // 分块虚拟边相连，而这里的邻接只含真实导线。若只设一个伪源，BFS 够不着的单元
        // distance 全走默认值 0，会连同种子所在星一起挤成一根几千 px 的超宽横带
        // （2026-09-17 真实数据实测：15 桩 + 5 设备同层，画布 4680px 宽）。
        // 因此逐连通分量补种子：取分量内度数最大的单元做枢纽（并列取 id 最小，保证确定性），
        // 枢纽在第一行、它的桩贴在下一行 —— 桩跟着设备走。
        for (Unit unit : units) {
            if (distance.containsKey(unit.id)) {
                continue;
            }
            List<String> component = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            Deque<String> collect = new ArrayDeque<>();
            seen.add(unit.id);
            collect.add(unit.id);
            while (!collect.isEmpty()) {
                String current = collect.poll();
                component.add(current);
                for (String neighbour : adjacency.getOrDefault(current, Set.of())) {
                    if (seen.add(neighbour)) {
                        collect.add(neighbour);
                    }
                }
            }
            String hub = component.stream()
                    .min(Comparator.comparingInt((String id) -> -degree.getOrDefault(id, 0))
                            .thenComparing(id -> id))
                    .orElse(unit.id);
            distance.put(hub, 0);
            Deque<String> hubQueue = new ArrayDeque<>();
            hubQueue.add(hub);
            spreadDistance(hubQueue, distance, adjacency);
        }

        for (Unit unit : units) {
            int withinBand = distance.getOrDefault(unit.id, 0);
            unit.rank = bandOf(unit) * LayoutConstants.BAND_RANK_WEIGHT + withinBand;
        }
    }

    /** BFS 扩散距离：队列里的单元向未赋距的邻居传播 +1。 */
    private void spreadDistance(Deque<String> queue, Map<String, Integer> distance,
                                Map<String, Set<String>> adjacency) {
        while (!queue.isEmpty()) {
            String current = queue.poll();
            int next = distance.get(current) + 1;
            for (String neighbour : adjacency.getOrDefault(current, Set.of())) {
                if (!distance.containsKey(neighbour)) {
                    distance.put(neighbour, next);
                    queue.add(neighbour);
                }
            }
        }
    }

    private int bandOf(Unit unit) {
        return unit.members.stream().mapToInt(LayoutNode::getBand).min().orElse(LayoutConstants.BAND_SIGNAL);
    }

    // ================================================================== 层内排序

    /**
     * 重心法降低连线交叉。
     *
     * <p>初始顺序取 id 字典序（<b>不是随机</b>），固定迭代
     * {@link LayoutConstants#BARYCENTER_ROUNDS} 轮，先自上而下再自下而上。
     * 无邻居的单元用自身当前序号作为重心，避免被推到队首或队尾。
     *
     * @return 按层号升序排列的层列表（层内顺序即最终水平顺序）
     */
    private List<List<Unit>> orderLayers(List<Unit> units, List<EdgeRef> refs) {
        Map<String, Set<String>> adjacency = new HashMap<>();
        for (EdgeRef ref : refs) {
            adjacency.computeIfAbsent(ref.a(), k -> new TreeSet<>()).add(ref.b());
            adjacency.computeIfAbsent(ref.b(), k -> new TreeSet<>()).add(ref.a());
        }

        Map<Integer, List<Unit>> layerMap = new TreeMap<>();
        for (Unit unit : units) {
            layerMap.computeIfAbsent(unit.rank, k -> new ArrayList<>()).add(unit);
        }
        List<List<Unit>> layers = new ArrayList<>(layerMap.values());
        for (List<Unit> layer : layers) {
            layer.sort(Comparator.comparing(u -> u.id));
        }

        Map<String, Integer> indexOf = new HashMap<>();
        for (List<Unit> layer : layers) {
            for (int i = 0; i < layer.size(); i++) {
                indexOf.put(layer.get(i).id, i);
            }
        }

        for (int round = 0; round < LayoutConstants.BARYCENTER_ROUNDS; round++) {
            for (int i = 1; i < layers.size(); i++) {
                sortByBarycenter(layers.get(i), layers.get(i - 1), adjacency, indexOf);
            }
            for (int i = layers.size() - 2; i >= 0; i--) {
                sortByBarycenter(layers.get(i), layers.get(i + 1), adjacency, indexOf);
            }
        }
        return layers;
    }

    private void sortByBarycenter(List<Unit> layer, List<Unit> reference,
                                  Map<String, Set<String>> adjacency, Map<String, Integer> indexOf) {
        Set<String> referenceIds = new LinkedHashSet<>();
        for (Unit unit : reference) {
            referenceIds.add(unit.id);
        }
        Map<String, Double> barycenter = new HashMap<>();
        for (Unit unit : layer) {
            double sum = 0;
            int count = 0;
            for (String neighbour : adjacency.getOrDefault(unit.id, Set.of())) {
                if (referenceIds.contains(neighbour)) {
                    sum += indexOf.getOrDefault(neighbour, 0);
                    count++;
                }
            }
            barycenter.put(unit.id, count == 0 ? indexOf.getOrDefault(unit.id, 0) : sum / count);
        }
        layer.sort(Comparator
                .<Unit>comparingDouble(u -> barycenter.getOrDefault(u.id, 0d))
                .thenComparing(u -> u.id));
        for (int i = 0; i < layer.size(); i++) {
            indexOf.put(layer.get(i).id, i);
        }
    }

    // ================================================================== 坐标

    /**
     * 分配单元坐标。
     *
     * <p>水平方向：先按层内顺序依次排布，再迭代「向邻居中线靠拢 + 保持最小间距 + 整层居中」。
     * 中线对齐是消除正交连线斜折的关键 —— 只做均匀间距的话，有连线的上下层节点
     * 列位置对不齐，正交路由必然拐斜。
     * <p>垂直方向：按层依次堆叠，层高取该层最高单元，层间留 {@link LayoutConstants#RANK_GAP}。
     */
    /**
     * 分配单元坐标（v2：栅格量化 + 尺寸联动间距 + 目标函数局部搜索）。
     *
     * <p>顺序：先竖向按层堆叠（量化），再横向量化排布，然后中线对齐，最后跑局部搜索。
     * 竖直方向先定的原因：局部搜索需要同时看到 x/y 才能评估交叉与斜折。
     *
     * <p>间距与尺寸联动：{@code gap = max(基础间距, PAD_RATIO × 前一个单元尺寸)}，
     * 避免宽节点（自适应撑开后可达上千 px）与死间距不匹配。
     *
     * <p>所有坐标经 {@code snapUp}（向上取整到 {@link LayoutConstants#GRID_STEP} 整数倍）
     * 推进，既保证「导出坐标 100% 落格」，又保证相邻间距不小于目标值。
     */
    private void placeCoordinates(List<List<Unit>> layers, List<EdgeRef> refs, Map<String, Unit> unitById) {
        if (layers.isEmpty()) {
            return;
        }
        Map<String, Set<String>> adjacency = new HashMap<>();
        for (EdgeRef ref : refs) {
            adjacency.computeIfAbsent(ref.a(), k -> new TreeSet<>()).add(ref.b());
            adjacency.computeIfAbsent(ref.b(), k -> new TreeSet<>()).add(ref.a());
        }

        assignLayerY(layers, refs);
        for (List<Unit> layer : layers) {
            assignLayerX(layer);
        }
        for (int round = 0; round < LayoutConstants.ALIGN_ROUNDS; round++) {
            for (List<Unit> layer : layers) {
                alignLayer(layer, adjacency, unitById);
                centerLayer(layer, maxLayerWidth(layers));
                regridLayer(layer);
            }
        }
    }

    /**
     * 竖向：自顶向下按层堆叠，层内垂直居中，坐标量化到栅格；层间距随层高联动。
     */
    private void assignLayerY(List<List<Unit>> layers, List<EdgeRef> refs) {
        double y = 0;
        Map<String, Integer> layerOf = new HashMap<>();
        for (int i = 0; i < layers.size(); i++) {
            for (Unit unit : layers.get(i)) layerOf.put(unit.id, i);
        }
        for (int layerIndex = 0; layerIndex < layers.size(); layerIndex++) {
            List<Unit> layer = layers.get(layerIndex);
            double layerHeight = layer.stream().mapToDouble(u -> u.height).max().orElse(0);
            for (Unit unit : layer) {
                unit.y = snap(y + (layerHeight - unit.height) / 2);
            }
            int channels = 0;
            for (EdgeRef ref : refs) {
                int a = layerOf.get(ref.a()), b = layerOf.get(ref.b());
                if (Math.min(a, b) <= layerIndex && Math.max(a, b) > layerIndex) channels++;
            }
            // 每个相邻层边界按跨层支路预留通道，少量连线不再固定空出 220 像素。
            y = snapUp(y + layerHeight + LayerSpacing.gap(layerHeight, channels));
        }
    }

    /**
     * 横向：层内按当前顺序从左到右量化排布，间距随前一个单元宽度联动。
     */
    private void assignLayerX(List<Unit> layer) {
        double x = 0;
        for (Unit unit : layer) {
            unit.x = snap(x);
            x = snapUp(x + unit.width + nodeGapFor(unit.width));
        }
    }

    /**
     * 把层内坐标重新量化到栅格，同时保持层内最小间距（只向右压紧，不会破格）。
     */
    private void regridLayer(List<Unit> layer) {
        for (int i = 0; i < layer.size(); i++) {
            Unit unit = layer.get(i);
            double target = snap(unit.x);
            if (i > 0) {
                Unit prev = layer.get(i - 1);
                double minX = snapUp(prev.x + prev.width + nodeGapFor(prev.width));
                unit.x = Math.max(target, minX);
            } else {
                unit.x = target;
            }
        }
    }

    /** 同层相邻单元的间距：{@code max(NODE_GAP, PAD_RATIO × 前一个单元宽度)}。 */
    private double nodeGapFor(double width) {
        return Math.max(LayoutConstants.NODE_GAP, LayoutConstants.PAD_RATIO * width);
    }

    private double maxLayerWidth(List<List<Unit>> layers) {
        double max = 0;
        for (List<Unit> layer : layers) {
            if (layer.isEmpty()) {
                continue;
            }
            Unit first = layer.get(0);
            Unit last = layer.get(layer.size() - 1);
            max = Math.max(max, last.x + last.width - first.x);
        }
        return max;
    }

    // ================================================================== 栅格

    /** 就近量化到 {@link LayoutConstants#GRID_STEP} 整数倍。 */
    private static double snap(double value) {
        return Math.round(value / LayoutConstants.GRID_STEP) * LayoutConstants.GRID_STEP;
    }

    /** 向上量化到 {@link LayoutConstants#GRID_STEP} 整数倍（保证间距只增不减）。 */
    private static double snapUp(double value) {
        return Math.ceil(value / LayoutConstants.GRID_STEP - 1e-9) * LayoutConstants.GRID_STEP;
    }

    /**
     * 把层内单元拉向各自邻居的中线，同时保持层内最小间距（不重叠）。
     *
     * <p>2026-10-14：<b>先按目标 x 给整层重排，再左到右压紧</b>。
     * 只压紧不重排时，目标在中部/左侧、但 id 靠前的单元会被"前一个单元"顶到最右
     * （实测：SP_IPW01 被推到 x=2072，而它连的模块在 x≈800 —— 一根线横穿整张图）。
     * 排序是稳定的（目标相同保持原顺序），同一输入永远得到同一份产物。
     */
    private void alignLayer(List<Unit> layer, Map<String, Set<String>> adjacency, Map<String, Unit> unitById) {
        int size = layer.size();
        if (size == 0) {
            return;
        }
        Map<String, Double> targetById = new HashMap<>();
        for (Unit unit : layer) {
            double sum = 0;
            int count = 0;
            for (String neighbourId : adjacency.getOrDefault(unit.id, Set.of())) {
                Unit neighbour = unitById.get(neighbourId);
                if (neighbour != null && neighbour != unit) {
                    sum += neighbour.centerX();
                    count++;
                }
            }
            targetById.put(unit.id, count == 0 ? unit.x : sum / count - unit.width / 2);
        }
        layer.sort(Comparator.comparingDouble(unit -> targetById.get(unit.id)));
        for (int i = 0; i < size; i++) {
            Unit unit = layer.get(i);
            double target = targetById.get(unit.id);
            double minX = i == 0
                    ? Double.NEGATIVE_INFINITY
                    : layer.get(i - 1).x + layer.get(i - 1).width + nodeGapFor(layer.get(i - 1).width);
            unit.x = Math.max(target, minX);
        }
    }

    /**
     * 整层水平居中（交叉轴居中）。
     */
    private void centerLayer(List<Unit> layer, double referenceWidth) {
        if (layer.isEmpty()) {
            return;
        }
        Unit first = layer.get(0);
        Unit last = layer.get(layer.size() - 1);
        double layerWidth = last.x + last.width - first.x;
        double shift = (referenceWidth - layerWidth) / 2 - first.x;
        if (Math.abs(shift) < 0.001) {
            return;
        }
        for (Unit unit : layer) {
            unit.x += shift;
        }
    }

    /**
     * 展开单元到成员节点：同组连接桩按 pin 升序纵向排列（垂直聚拢由此保证）。
     */
    private void expandUnits(List<Unit> units) {
        for (Unit unit : units) {
            if (unit.horizontal) {
                // 绞接点圆点行：同一行、按 pin 升序从左到右，串联线是短横线（对齐参考图）；
                // 坐标量化到栅格，间距向上取整 —— 圆点落格的同时「编号仍放得下」。
                double cursor = unit.x;
                for (LayoutNode member : unit.members) {
                    member.setX(snap(cursor));
                    member.setY(snap(unit.y + (unit.height - member.getHeight()) / 2));
                    member.setRank(unit.rank);
                    cursor = snapUp(cursor + member.getWidth() + unit.gap);
                }
            } else {
                // 单成员单元：坐标即单元坐标
                LayoutNode member = unit.members.get(0);
                member.setX(snap(unit.x));
                member.setY(snap(unit.y));
                member.setRank(unit.rank);
            }
        }
    }

    /**
     * 把块内坐标平移到以 0 为起点，消除对齐过程产生的负坐标。
     */
    private void normalizeToOrigin(List<LayoutNode> block) {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        for (LayoutNode node : block) {
            minX = Math.min(minX, node.getX());
            minY = Math.min(minY, node.getY());
        }
        if (minX == Double.MAX_VALUE) {
            return;
        }
        for (LayoutNode node : block) {
            node.setX(node.getX() - minX);
            node.setY(node.getY() - minY);
        }
    }

    // ================================================================== 端口定向

    /**
     * 按最终坐标把端口重新分到 top / bottom。
     *
     * <p>二着色只保证「同一条导线两端分组相反」，但它不知道节点实际谁在上谁在下。
     * 坐标落定后，端口应该朝向对端节点：对端在上 → 本端用 top，对端在下 → 用 bottom。
     * 这样既满足技能文档「阶段四：端口取反」，又能让正交连线走最短路径。
     * <p>位移小于半个节点高度时不调整，避免同层连线被反复翻转。
     */
    private void refinePortGroups(List<LayoutNode> block, List<LayoutWire> wires, Map<String, LayoutNode> nodeById) {
        Map<String, Set<String>> portNeighbours = new HashMap<>();
        for (LayoutWire wire : wires) {
            link(portNeighbours, wire.getSourceId(), wire.getSourcePortId(), wire.getTargetId(), wire.getTargetPortId());
            link(portNeighbours, wire.getTargetId(), wire.getTargetPortId(), wire.getSourceId(), wire.getSourcePortId());
        }
        for (LayoutNode node : block) {
            for (LayoutNode.Port port : node.getPorts()) {
                Set<String> neighbours = portNeighbours.get(portKey(node.getId(), port.getId()));
                if (neighbours == null || neighbours.isEmpty()) {
                    continue;
                }
                double sumX = 0;
                double sumY = 0;
                int count = 0;
                for (String neighbourId : neighbours) {
                    LayoutNode neighbour = nodeById.get(neighbourId);
                    if (neighbour == null) {
                        continue;
                    }
                    sumX += neighbour.centerX();
                    sumY += neighbour.centerY();
                    count++;
                }
                if (count == 0) {
                    continue;
                }
                double dy = sumY / count - node.centerY();

                // 对接插件连接桩受硬约束（校验 rule 3 与前端插件符号只支持上下）：只按垂直几何定向。
                if (node.isTerminal()) {
                    if (Math.abs(dy) > node.getHeight() / 2) {
                        port.setGroup(dy < 0 ? LayoutConstants.GROUP_TOP : LayoutConstants.GROUP_BOTTOM);
                    }
                    continue;
                }
                // 其余节点（元件 / 部分元件 / 接地 / 保险丝盒）的连接桩**一律上下两侧**：
                // 端口契约（SKILL.md「阶段四：端口取反」）只有 top/bottom，左右桩会让桩跑到框的侧边
                // （用户 2026-10-13 反馈的截图：CN04 挂在元件左边缘）。对端在上 → top，在下 → bottom；
                // 垂直方向几乎等高（同层邻居）时统一给 bottom，保持「同层连线走下方」的稳定形态。
                port.setGroup(dy < -TIE_TOLERANCE ? LayoutConstants.GROUP_TOP : LayoutConstants.GROUP_BOTTOM);
            }
        }
    }

    private void link(Map<String, Set<String>> index, String nodeId, String portId, String neighbourId, String neighbourPortId) {
        String key = portKey(nodeId, portId);
        if (key == null || neighbourId == null) {
            return;
        }
        index.computeIfAbsent(key, k -> new TreeSet<>()).add(neighbourId);
    }

    // ================================================================== 端口排序（①）

    /**
     * 同侧端口按「对端重心」排序。
     *
     * <p>端口沿边的位置 = 它在同组内的顺序（均分，口径见 {@link LayoutAligner} 与
     * {@link LayoutMetrics} 的锚点计算）。多针脚宽节点（8 针脚元件、电源束）若按 pinNo 原序铺开，
     * 端口与对端的左右关系就会交叉，导线在节点两侧互相穿插 —— 本 pass 按对端中心坐标
     * （top/bottom 看 x，left/right 看 y）重排同侧端口，让「左边的对端接左边的端口」。
     *
     * <p>只重排、不改朝向；无对端的端口沉底并保持原相对顺序（显式下标兜底，不依赖排序稳定性）；
     * 全部键由导线顺序推导，无哈希迭代，同输入必得同一结果。
     */
    private void orderPortsByNeighbour(List<LayoutNode> block, List<LayoutWire> wires,
                                       Map<String, LayoutNode> nodeById) {
        Map<String, double[]> neighbourSum = new HashMap<>();
        for (LayoutWire wire : wires) {
            accumulateNeighbour(neighbourSum, nodeById, wire.getSourceId(), wire.getSourcePortId(), wire.getTargetId(), wire.getTargetPortId());
            accumulateNeighbour(neighbourSum, nodeById, wire.getTargetId(), wire.getTargetPortId(), wire.getSourceId(), wire.getSourcePortId());
        }
        for (LayoutNode node : block) {
            reorderSide(node, LayoutConstants.GROUP_TOP, neighbourSum, true);
            reorderSide(node, LayoutConstants.GROUP_BOTTOM, neighbourSum, true);
            reorderSide(node, LayoutConstants.GROUP_LEFT, neighbourSum, false);
            reorderSide(node, LayoutConstants.GROUP_RIGHT, neighbourSum, false);
        }
    }

    /** 端口 → 对端坐标累加：[sumX, sumY, count]。 */
    private void accumulateNeighbour(Map<String, double[]> sum, Map<String, LayoutNode> nodeById,
                                     String nodeId, String portId, String neighbourId, String neighbourPortId) {
        String key = portKey(nodeId, portId);
        LayoutNode neighbour = nodeById.get(neighbourId);
        if (key == null || neighbour == null) {
            return;
        }
        double[] slot = sum.computeIfAbsent(key, k -> new double[3]);
        var anchor = PortGeometry.anchor(neighbour, neighbourPortId);
        slot[0] += anchor.x();
        slot[1] += anchor.y();
        slot[2] += 1;
    }

    /**
     * 重排节点某一条边上的端口（就地写回 {@code ports} 的对应下标，其余侧不受影响）。
     */
    private void reorderSide(LayoutNode node, String side, Map<String, double[]> neighbourSum, boolean byX) {
        List<LayoutNode.Port> ports = node.getPorts();
        int size = ports.size();
        List<Integer> indices = new ArrayList<>();
        List<LayoutNode.Port> peers = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            if (sameGroup(ports.get(i).getGroup(), side)) {
                indices.add(i);
                peers.add(ports.get(i));
            }
        }
        if (peers.size() < MIN_PORTS_TO_REORDER) {
            return;
        }
        double[] keys = new double[peers.size()];
        for (int i = 0; i < peers.size(); i++) {
            double[] slot = neighbourSum.get(portKey(node.getId(), peers.get(i).getId()));
            keys[i] = slot == null || slot[2] == 0
                    ? Double.POSITIVE_INFINITY
                    : (byX ? slot[0] / slot[2] : slot[1] / slot[2]);
        }
        Integer[] order = new Integer[peers.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> {
            int cmp = Double.compare(keys[a], keys[b]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        for (int k = 0; k < order.length; k++) {
            ports.set(indices.get(k), peers.get(order[k]));
        }
    }

    private static String portKey(String nodeId, String portId) {
        return nodeId == null || portId == null ? null : nodeId + "|" + portId;
    }

    // ================================================================== 输出

    private void emit(BlockResult block, double offsetX, double offsetY,
                      List<X6Node> outNodes, List<X6Edge> outEdges, LayoutOptions options,
                      Long vehicleModelId) {
        // 块偏移也量化到栅格：块内坐标已落格，偏移落格才能保证导出坐标 100% 落格。
        double ox = snap(offsetX);
        double oy = snap(offsetY);
        for (LayoutNode node : block.nodes()) {
            outNodes.add(LayoutQuality.node(node, ox, oy));
        }
        // 正交路由：坐标定稿后统一分配折点（可关；关闭时前端回退自身 orth 路由）。
        Map<String, List<X6Position>> verticesByWire = options.orthogonalVertices()
                ? routeBlock(block, ox, oy)
                : Map.of();
        for (LayoutWire wire : block.wires()) {
            outEdges.addAll(toX6Edges(wire, verticesByWire.getOrDefault(wire.key(), List.of()), vehicleModelId));
        }
    }

    // ================================================================== 正交路由

    /**
     * 为一个块内的所有导线计算正交折点（块内局部坐标 → 加块偏移后的 X6 坐标）。
     *
     * <p>坐标定稿后统一路由：这样通道分配能同时看到所有边的真实端点，且顺序固定（按边键）、
     * 结果可复现。
     */
    private Map<String, List<X6Position>> routeBlock(BlockResult block, double ox, double oy) {
        Map<String, List<X6Position>> result = new LinkedHashMap<>();
        LayoutQuality.routes(block.nodes(), block.wires()).forEach((key, points) -> result.put(key,
                points.stream().map(p -> new X6Position(round2(ox + p.x()), round2(oy + p.y()))).toList()));
        return result;
    }

    private static boolean sameGroup(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /**
     * 一条连接关系 → 一条或两条 X6 边。
     *
     * <p>双色线输出主边（外层色、有中文标签）+ 副边（内层色、无标签），
     * 两条线同为直角折线（不再发 rounded connector），与技能文档「阶段三：边」一致。
     * 所有边一律 {@code targetMarker=null}（无箭头）。
     *
     * @param vertices 正交折点（主边 / 副边共用同一组折点，保证两条线重合走线）；空表示直连
     * @param vehicleModelId 车型ID，用于按车型取线色字典；为空按通用模板
     */
    private List<X6Edge> toX6Edges(LayoutWire wire, List<X6Position> vertices, Long vehicleModelId) {
        String source = wire.getSourceId();
        String target = wire.getTargetId();
        List<X6Position> pass = vertices == null || vertices.isEmpty() ? null : vertices;

        if (wire.isSerialLink()) {
            return List.of(new X6Edge(
                    new X6Terminal(source, null),
                    new X6Terminal(target, null),
                    List.of(),
                    new X6EdgeAttrs(new X6LineAttrs(COLOR_SERIAL, STROKE_SERIAL, null)),
                    null,
                    pass));
        }

        X6Terminal sourceTerminal = new X6Terminal(source, wire.getSourcePortId());
        X6Terminal targetTerminal = new X6Terminal(target, wire.getTargetPortId());
        WireStyleResolver.Resolved resolved = WireStyleResolver.resolve(wire.getColorCode(), vehicleModelId);
        String label = WireStyleResolver.label(wire.getColorCode(), wire.getArea(), vehicleModelId);

        if (!resolved.dual()) {
            return List.of(new X6Edge(
                    sourceTerminal,
                    targetTerminal,
                    List.of(label(label)),
                    new X6EdgeAttrs(new X6LineAttrs(resolved.outerCss(), STROKE_SINGLE, null)),
                    null,
                    pass));
        }
        // 主边：外层色 + 线色标签
        X6Edge main = new X6Edge(
                sourceTerminal,
                targetTerminal,
                List.of(label(label)),
                new X6EdgeAttrs(new X6LineAttrs(resolved.outerCss(), STROKE_DUAL_MAIN, null)),
                null,
                pass);
        // 副边：内层色，无标签；拐角与主边同为直角（不再发 rounded）
        X6Edge sub = new X6Edge(
                sourceTerminal,
                targetTerminal,
                List.of(),
                new X6EdgeAttrs(new X6LineAttrs(resolved.innerCss(), STROKE_DUAL_SUB, null)),
                null,
                pass);
        return List.of(main, sub);
    }

    private X6Label label(String text) {
        return new X6Label(new X6LabelAttrs(new X6LabelText(text)), LABEL_POSITION);
    }

    // ================================================================== 小工具

    /**
     * 保留两位小数：消除浮点累加误差（{@code 0.30000000000000004}）导致的坐标抖动。
     */
    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
