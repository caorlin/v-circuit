package com.forcartech.common.core.layout.engine;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 节点尺寸自适应：按框内文字的实际宽度把元件方框撑开。
 *
 * @author zyj
 * @date 2026/9/16
 * @description
 * <p><b>要解决的问题</b>：元件方框原来固定 140×60，但框内要放三类文字 ——
 * 中间的器件名（11px）、上/下边缘内侧的针脚定义（9px）、外侧的针脚编号（9px）。
 * 端口在一条边上是按 {@code x = width * (i+0.5)/k} <b>均分</b>摆放的，
 * 所以一条边上挂 k 个端口时每个端口只分到 {@code width/k} 的槽宽。
 * 真实数据里一个元件常挂 5 个端口、定义又是「车身控制器信号」这样的长词，
 * 140/5 = 28px 的槽宽根本放不下，文字必然互相压在一起。
 *
 * <p><b>判定依据（两个约束取大者）</b>，设某条边上有 k 个端口、该边上最长标签宽 t：
 * <ul>
 *   <li><b>相邻不重叠</b>（k ≥ 2）：锚点间距 {@code width/k} 必须容得下两个半宽 + 间隔，
 *       即 {@code width ≥ k * (t + GAP)}；</li>
 *   <li><b>不越界</b>：最外侧锚点距边界 {@code width/(2*k)}，须容得下半个文字宽 + 留白，
 *       即 {@code width ≥ 2*k * (t/2 + EDGE_PADDING)}（k=1 时这就是主约束）。</li>
 * </ul>
 * 再与「器件名 + 左右留白」取大，得到最终宽度。高度不做自适应：框内只有
 * 「上定义 / 器件名 / 下定义」三行，垂直方向不挤，一律取 {@link LayoutConstants#H_COMPONENT}
 * 的标准口径（25mm × 4 单位/mm = 100），拥挤的只是水平方向。
 *
 * <p><b>只作用于元件类节点</b>（{@link LayoutConstants#SHAPE_COMPONENT} /
 * {@link LayoutConstants#SHAPE_PARTIAL}）。对接插件连接桩是 64×64 的插头符号，
 * 撑宽会破坏符号比例；接地符号、绞接点、保险丝盒本身不含框内文字。
 *
 * <p><b>确定性</b>：纯算术，无随机、无外部字体依赖，遍历顺序取固定分组顺序。
 */
@Slf4j
public final class NodeAutoSizer {

    /** 参与自适应撑宽的 shape（顺序固定，便于日志与调试复现） */
    private static final List<String> AUTO_SHAPES = List.of(
            LayoutConstants.SHAPE_COMPONENT,
            LayoutConstants.SHAPE_PARTIAL,
            // 保险丝盒也吃这条规则（2026-10-13 补）：它不带框内文字，但框沿外侧挂端口标签
            // （IP79-1/IP79-2 这类），同侧 ≥2 个标签时 200 的基线宽度同样会压字 ——
            // 用同一套「按标签宽度撑开」处理，比给盒子单独放宽常量可靠。
            LayoutConstants.SHAPE_FUSE_BOX);

    /** 分组遍历顺序固定为 top → bottom → left → right，避免依赖 Map 迭代顺序 */
    private static final List<String> GROUP_ORDER = LayoutConstants.ALL_GROUPS;

    private NodeAutoSizer() {
    }

    /**
     * 该 shape 是否参与自适应撑宽。
     *
     * <p>测试与预览工具用它来界定「文字不重叠」这条不变量的适用范围。
     */
    public static boolean supports(String shape) {
        return AUTO_SHAPES.contains(shape);
    }

    /**
     * 同一束线两端采用共同的最小槽宽，让窄模块能容纳对端较长的针脚定义。
     * 必须在手动尺寸覆盖之前调用，用户指定的宽高仍由 applyManual 最后决定。
     */
    public static void applyConnected(List<LayoutNode> nodes, List<LayoutWire> wires) {
        Map<String, Double> labelWidths = new LinkedHashMap<>();
        for (LayoutNode node : nodes) {
            for (LayoutNode.Port port : node.getPorts()) {
                labelWidths.put(node.getId() + "|" + port.getId(), TextMetrics.maxWidth(
                        LayoutConstants.FONT_PORT_LABEL, port.getPinNo(), port.getDefinition()));
            }
        }
        Map<String, Double> connectedWidths = new LinkedHashMap<>(labelWidths);
        for (LayoutWire wire : wires) {
            if (wire.isSerialLink()) continue;
            String source = wire.getSourceId() + "|" + wire.getSourcePortId();
            String target = wire.getTargetId() + "|" + wire.getTargetPortId();
            double width = Math.max(labelWidths.getOrDefault(source, 0.0), labelWidths.getOrDefault(target, 0.0));
            connectedWidths.merge(source, width, Math::max);
            connectedWidths.merge(target, width, Math::max);
        }
        for (LayoutNode node : nodes) {
            if (!supports(node.getShape())) continue;
            double width = node.getWidth();
            for (String side : List.of("top", "bottom")) {
                var ports = node.getPorts().stream().filter(p -> side.equals(p.getGroup())).toList();
                double label = ports.stream().mapToDouble(p -> connectedWidths.getOrDefault(
                        node.getId() + "|" + p.getId(), 0.0)).max().orElse(0);
                width = Math.max(width, ports.size() * (label + Math.max(
                        LayoutConstants.PORT_LABEL_GAP, 2 * LayoutConstants.PORT_LABEL_EDGE_PADDING)));
            }
            node.resize(Math.ceil(width / LayoutConstants.GRID_STEP) * LayoutConstants.GRID_STEP, node.getHeight());
        }
    }

    /**
     * 就地回填所有节点的自适应尺寸。
     *
     * <p>必须在端口挂载（{@link LayoutNormalizer}）之后、分块布局之前调用 ——
     * 撑宽的依据是端口上的 pinNo 与 definition，这时才齐备。
     *
     * @param nodes 归一化产物，非空
     */
    public static void apply(List<LayoutNode> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            return;
        }
        for (LayoutNode node : nodes) {
            double[] size = sizeFor(node);
            node.resize(size[0], size[1]);
            if (size[0] > LayoutConstants.W_COMPONENT_NOTICE) {
                // 不截断（截断会把文字重新叠起来），只暴露出来便于排查异常数据
                log.warn("节点自适应尺寸偏宽: id={}, width={}, 端口数={}",
                        node.getId(), size[0], node.getPorts().size());
            }
        }
    }

    /**
     * 计算某节点的自适应尺寸。
     *
     * @return {@code [width, height]}；不参与自适应的 shape 返回基线尺寸
     */
    public static double[] sizeFor(LayoutNode node) {
        if (node == null) {
            return new double[]{LayoutConstants.W_COMPONENT, LayoutConstants.H_COMPONENT};
        }
        double[] base = LayoutConstants.sizeOf(node.getShape());
        if (!supports(node.getShape())) {
            return base;
        }
        double width = Math.max(base[0], widthForName(node.getLabel()));

        Map<String, List<LayoutNode.Port>> byGroup = groupPorts(node);
        for (String group : GROUP_ORDER) {
            width = Math.max(width, widthForGroup(byGroup.get(group), group));
        }
        return new double[]{width, base[1]};
    }

    /**
     * 用「用户手拖的尺寸」覆盖自动尺寸。
     *
     * <p>调用方（{@link CircuitLayoutEngine#layoutBlock}）必须在 {@link #apply(List)} 之后、
     * 第二遍 {@code computeGeometry} 之前调用本方法 —— 这样手拖后的宽度会参与端口锚点重分布，
     * 且不会被自动尺寸覆盖回去。
     *
     * <p><b>不按 shape 过滤</b>：任何 shape（含 {@code circuit-terminal}）只要出现在覆盖表就生效，
     * 因为能进表里说明是用户显式拖动的节点，引擎不应把它改回基线尺寸。
     *
     * @param nodes        归一化产物
     * @param manualSizes  节点 id → {@code [width, height]}；空或 null 时本方法为 no-op
     */
    public static void applyManual(List<LayoutNode> nodes, Map<String, double[]> manualSizes) {
        if (nodes == null || manualSizes == null || manualSizes.isEmpty()) {
            return;
        }
        for (LayoutNode node : nodes) {
            double[] size = manualSizes.get(node.getId());
            if (size == null || size.length != 2) {
                continue;
            }
            // 直接回填：size 已由解析层校验为有限正数，引擎层只负责套用
            node.resize(size[0], size[1]);
        }
    }

    /**
     * 器件名所需宽度：字号 11，居中。须同时满足两条约束，取较大者。
     *
     * <ul>
     *   <li><b>旧口径（边距）</b>：名字本身宽度 + 左右各 {@link LayoutConstants#NAME_PADDING}，
     *       保证短名也有基本留白；</li>
     *   <li><b>新口径（不被省略号截断）</b>：前端 {@code .comp-name} 的
     *       {@code max-width: 90%} 要求 {@code width ≥ nameWidth / 0.9}
     *       （见 {@link LayoutConstants#NAME_MAX_WIDTH_RATIO} 注释）。</li>
     * </ul>
     * 只取 padding 会导致长名在画布上仍被前端 ellipsis 截断，故以两者较大值为准。
     */
    private static double widthForName(String label) {
        double nameText = TextMetrics.width(label, LayoutConstants.FONT_NODE_NAME);
        double byPadding = nameText + 2 * LayoutConstants.NAME_PADDING;
        double byRatio = nameText / LayoutConstants.NAME_MAX_WIDTH_RATIO;
        return Math.max(byPadding, byRatio);
    }

    /**
     * 一条边上的端口所需宽度。
     *
     * <p>框外针脚编号与框内针脚定义共用同一个锚点 x，因此按两者的较宽值参与计算。
     */
    private static double widthForGroup(List<LayoutNode.Port> ports, String group) {
        if (ports == null || ports.isEmpty()) {
            return 0;
        }
        double maxLabel = 0;
        for (LayoutNode.Port port : ports) {
            maxLabel = Math.max(maxLabel, TextMetrics.maxWidth(
                    LayoutConstants.FONT_PORT_LABEL, port.getPinNo(), port.getDefinition()));
        }
        if (maxLabel <= 0) {
            return 0;
        }
        int k = ports.size();
        // 左右侧端口：标签沿纵向堆叠（框内 defLabel 单列），水平方向只需容下「一列」文字；
        // 若套用上/下的 k·(label+gap) 口径，会把方框横向撑得极大（左右侧并不共享横向槽位）。
        if (LayoutConstants.GROUP_LEFT.equals(group) || LayoutConstants.GROUP_RIGHT.equals(group)) {
            return maxLabel + 2 * LayoutConstants.PORT_LABEL_EDGE_PADDING;
        }
        // 约束一：相邻锚点间距容得下两个半宽 + 间隔（只有一个端口时不存在相邻对）
        double adjacent = k >= 2
                ? k * (maxLabel + LayoutConstants.PORT_LABEL_GAP)
                : 0;
        // 约束二：最外侧锚点不越出节点边界
        double edge = 2 * k * (maxLabel / 2 + LayoutConstants.PORT_LABEL_EDGE_PADDING);
        return Math.max(adjacent, edge);
    }

    /** 按 top / bottom 分组，组内保持端口原有顺序（锚点顺序 = 端口顺序） */
    private static Map<String, List<LayoutNode.Port>> groupPorts(LayoutNode node) {
        Map<String, List<LayoutNode.Port>> byGroup = new LinkedHashMap<>();
        for (String group : GROUP_ORDER) {
            byGroup.put(group, new ArrayList<>());
        }
        for (LayoutNode.Port port : node.getPorts()) {
            String group = port.getGroup() == null
                    ? LayoutConstants.GROUP_TOP
                    : port.getGroup().trim().toLowerCase(Locale.ROOT);
            byGroup.computeIfAbsent(group, k -> new ArrayList<>()).add(port);
        }
        return byGroup;
    }
}
