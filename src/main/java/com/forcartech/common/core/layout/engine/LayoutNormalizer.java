package com.forcartech.common.core.layout.engine;

import com.forcartech.model.dto.graph.LineAttribute;
import com.forcartech.model.dto.graph.relationship.CircuitGraph;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 把 {@link CircuitGraph} 摊平为布局引擎的输入模型。
 *
 * @author zyj
 * @date 2026/9/16
 * @description
 * <p>这一步承担了原先由模型负责的四件事，全部改为确定性推导：
 * <ol>
 *   <li><b>节点全集</b>：{@code wires} 引用但 {@code nodes} 里缺失的端点按编号规则补建
 *       （{@code SP_} → hinge、{@code X_Y_数字} → plugin、其余 → component）；</li>
 *   <li><b>绞接点拆分</b>：接入的<b>节点数</b>超过 3 个才拆，每个节点各占一个圆点
 *       （{@code _1.._N}），圆点之间依次串联成一条链（不成环）；</li>
 *   <li><b>端口生成</b>：普通/接地节点按 pinNo 去重，对接插件每根导线独占 {@code pinNo_N}；</li>
 *   <li><b>端口分组</b>：{@code L}→top、{@code R}→bottom 作为硬约束，纯数字 pin 走二着色传播，
 *       保证「同一条导线两端分组相反」（对应技能文档「阶段四：端口取反」）。</li>
 * </ol>
 * <p>数据异常一律记入 {@code warnings} 而不是抛异常 —— 一条脏导线不该阻断整张图。
 */
public class LayoutNormalizer {

    /** 绞接点编号前缀 */
    private static final String HINGE_PREFIX = "SP_";

    private static final String TYPE_COMPONENT = "component";
    private static final String TYPE_PLUGIN = "plugin";
    private static final String TYPE_HINGE = "hinge";

    /** 绞接点串联线的伪线号前缀 */
    private static final String SERIAL_WIRE_PREFIX = "SERIAL_";

    /** 绞接点拆分阈值：接入的**节点数**超过该值才拆（用户口径：3 个及以下不拆） */
    private static final int HINGE_SPLIT_MAX_NODES = 3;

    /**
     * 归一化入口。
     *
     * @param graph 后端拼装的连接关系（节点 + 导线）
     * @return 布局输入；graph 为空时返回空输入
     */
    public LayoutInput normalize(CircuitGraph graph) {
        List<String> warnings = new ArrayList<>();
        if (graph == null) {
            return new LayoutInput(List.of(), List.of(), warnings, null);
        }

        // ---------- 1. 声明节点（按 id 去重，保留首个） ----------
        Map<String, String> typeByNode = new LinkedHashMap<>();
        Map<String, String> nameByNode = new LinkedHashMap<>();
        if (graph.getNodes() != null) {
            for (CircuitGraph.CircuitNode node : graph.getNodes()) {
                if (node == null || isBlank(node.getNodeNo())) {
                    continue;
                }
                String id = node.getNodeNo().trim();
                if (typeByNode.containsKey(id)) {
                    continue;
                }
                typeByNode.put(id, resolveType(node.getType(), id));
                nameByNode.put(id, node.getNodeName());
            }
        }

        List<CircuitGraph.CircuitWires> rawWires =
                graph.getWires() == null ? List.of() : graph.getWires();

        // ---------- 2. 补建 wires 引用但 nodes 缺失的端点 ----------
        Set<String> syntheticNodes = new HashSet<>();
        for (CircuitGraph.CircuitWires wire : rawWires) {
            if (wire == null) {
                continue;
            }
            for (CircuitGraph.PinDTO pin : new CircuitGraph.PinDTO[]{wire.getSource(), wire.getTarget()}) {
                if (pin == null || isBlank(pin.getNodeNo())) {
                    continue;
                }
                String id = pin.getNodeNo().trim();
                if (!typeByNode.containsKey(id)) {
                    String type = inferType(id);
                    typeByNode.put(id, type);
                    nameByNode.put(id, "");
                    syntheticNodes.add(id);
                    warnings.add("补建缺失节点: " + id + " -> " + type);
                }
            }
        }

        // 注：fuse 类型不再降级为 component —— fuse_box 与普通元件一样在端点处挂载端口，
        // 「保险盒参与连线」不再是需要规避的场景，形状语义与前端 FuseBoxNode 对齐。

        // ---------- 3. 绞接点按「接入的节点」拆分 ----------
        // 用户口径（2026-09-18）：连接到同一绞接点的**节点数超过三个**才拆；
        // 拆出来后**每个节点各占一个圆点**（该节点的所有导线都落在同一个圆点上，
        // 同一根导线不会横跨两个圆点），圆点之间依次串联成一条链 —— 只能是链，不能成环。
        // 接入节点数 ≤ 3 时保持单点不拆。
        Map<String, List<String>> hingeNeighbours = new LinkedHashMap<>();
        for (CircuitGraph.CircuitWires wire : rawWires) {
            if (wire == null) {
                continue;
            }
            collectHingeNeighbour(hingeNeighbours, wire.getSource(), wire.getTarget(), typeByNode);
            collectHingeNeighbour(hingeNeighbours, wire.getTarget(), wire.getSource(), typeByNode);
        }
        Map<String, Map<String, String>> hingeNodeInstance = new LinkedHashMap<>();
        Map<String, String> hingeOriginByInstance = new LinkedHashMap<>();
        Map<String, Integer> hingeSeqByInstance = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : hingeNeighbours.entrySet()) {
            String hingeId = entry.getKey();
            // 顺序按编号固定，保证同一输入永远得到同一份拆分结果
            List<String> neighbours = entry.getValue().stream().distinct().sorted().toList();
            if (neighbours.size() <= HINGE_SPLIT_MAX_NODES) {
                continue;
            }
            Map<String, String> instanceByNeighbour = new LinkedHashMap<>();
            for (int seq = 0; seq < neighbours.size(); seq++) {
                String instanceId = uniqueNodeId(typeByNode, hingeId + "_" + (seq + 1));
                instanceByNeighbour.put(neighbours.get(seq), instanceId);
                // 记录实例归属：布局期按原编号聚拢（同一绞接点的圆点同一行横排），串联线才是短横线
                hingeOriginByInstance.put(instanceId, hingeId);
                hingeSeqByInstance.put(instanceId, seq + 1);
            }
            hingeNodeInstance.put(hingeId, instanceByNeighbour);
        }
        for (Map.Entry<String, Map<String, String>> entry : hingeNodeInstance.entrySet()) {
            String hingeId = entry.getKey();
            boolean synthetic = syntheticNodes.contains(hingeId);
            typeByNode.remove(hingeId);
            nameByNode.remove(hingeId);
            for (String instanceId : entry.getValue().values()) {
                typeByNode.put(instanceId, TYPE_HINGE);
                // 圆点显示原编号（参考图里绞接点编号标在圆点旁）
                nameByNode.put(instanceId, hingeId);
                if (synthetic) {
                    syntheticNodes.add(instanceId);
                }
            }
        }

        // ---------- 4. 对接插件名称回退值：仅当 nodeName 缺失时使用 ----------
        Map<String, String> terminalLabel = new HashMap<>();
        for (CircuitGraph.CircuitWires wire : rawWires) {
            if (wire == null) {
                continue;
            }
            collectTerminalLabel(terminalLabel, wire.getSource(), typeByNode);
            collectTerminalLabel(terminalLabel, wire.getTarget(), typeByNode);
        }

        // ---------- 4.5 对接插件按 pin 拆分 ----------
        // 技能文档假定「输入中每个 plugin 节点已按 pin 拆分」，但真实数据并不是这样：
        // 对接插件在 getNodeInfoList() 里按 nodeNo 分组，一个插件对（如 CN08《IP69）
        // 的 N 个 pin 共用一个 nodeNo，于是变成「一个节点 + N 个端口」。
        // 前端 circuit-terminal 是 12×28 的小插件符号，N 个端口挤在同一条边上必然重叠
        // （pinNo 与 definition 糊成一团）。这里在布局前按 pin 拆成 N 个独立连接桩，
        // id 形如 <插件id>_<序号>，交给引擎已有的「同插件标识垂直聚拢 + pin 升序」机制摆放。
        Map<String, List<String>> pluginPins = new LinkedHashMap<>();
        for (CircuitGraph.CircuitWires wire : rawWires) {
            if (wire == null) {
                continue;
            }
            collectPluginPin(pluginPins, wire.getSource(), typeByNode);
            collectPluginPin(pluginPins, wire.getTarget(), typeByNode);
        }
        Map<String, Map<String, String>> pluginPinInstance = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : pluginPins.entrySet()) {
            String pluginId = entry.getKey();
            List<String> sortedPins = sortPins(entry.getValue());
            if (sortedPins.size() < 2) {
                // 只有一个 pin：本就等价于一个连接桩，保持原 id 不动
                continue;
            }
            Map<String, String> instanceByPin = new LinkedHashMap<>();
            for (int seq = 0; seq < sortedPins.size(); seq++) {
                instanceByPin.put(sortedPins.get(seq),
                        uniqueNodeId(typeByNode, pluginId + "_" + (seq + 1)));
            }
            pluginPinInstance.put(pluginId, instanceByPin);
        }
        for (Map.Entry<String, Map<String, String>> entry : pluginPinInstance.entrySet()) {
            String pluginId = entry.getKey();
            boolean synthetic = syntheticNodes.contains(pluginId);
            // 拆桩前先取出原节点的 nodeName（名称真源）；缺失时才回退到插件对名
            String pluginName = isBlank(nameByNode.get(pluginId))
                    ? pluginPairName(pluginId) : nameByNode.get(pluginId);
            typeByNode.remove(pluginId);
            nameByNode.remove(pluginId);
            for (Map.Entry<String, String> instance : entry.getValue().entrySet()) {
                String instanceId = instance.getValue();
                typeByNode.put(instanceId, TYPE_PLUGIN);
                // 连接桩沿用原节点的 nodeName，与未拆桩路径同源
                nameByNode.put(instanceId, pluginName);
                if (synthetic) {
                    syntheticNodes.add(instanceId);
                }
            }
        }

        // ---------- 5. 构建节点（绞接点按拆分数量展开） ----------
        List<LayoutNode> nodes = new ArrayList<>();
        Map<String, LayoutNode> nodeById = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : typeByNode.entrySet()) {
            String id = entry.getKey();
            String type = entry.getValue();
            String name = nameByNode.get(id);

            if (TYPE_HINGE.equals(type)) {
                String origin = hingeOriginByInstance.get(id);
                if (origin == null) {
                    addNode(nodes, nodeById, id, type, name, null, null, syntheticNodes.contains(id));
                } else {
                    // 拆分实例：挂原编号作组键（引擎同组横排聚拢，串联线保持短横线）+ 实例序号
                    addNode(nodes, nodeById, id, type, name, origin,
                            origin, hingeSeqByInstance.get(id), syntheticNodes.contains(id));
                }
                continue;
            }

            String pluginGroupKey = TYPE_PLUGIN.equals(type) ? pluginGroupKeyOf(id) : null;
            Integer pluginPin = TYPE_PLUGIN.equals(type) ? pluginPinOf(id) : null;
            // nodeName 是「节点属性 - 名称」的唯一真源（对接插件的 nodeName 由
            // CircuitWiresServiceImpl#setPluginVertexAttribute 按连接符口径生成，如 `CN08 IP69`）。
            // 仅在 nodeName 缺失时才回退到插件对名，避免插件节点出现空名称。
            if (TYPE_PLUGIN.equals(type) && isBlank(name) && terminalLabel.containsKey(id)) {
                name = terminalLabel.get(id);
            }
            addNode(nodes, nodeById, id, type, name, null, pluginGroupKey, pluginPin, syntheticNodes.contains(id));
        }

        // ---------- 6. 展开导线并挂载端口 ----------
        // 注意：CircuitGraph.CircuitWires 并不携带线号（线号只存在于建图用的 CircuitEdge 上），
        // 这里用序号生成一个仅用于日志的伪线号，不写入输出。
        List<LayoutWire> wires = new ArrayList<>();
        for (int wireIndex = 0; wireIndex < rawWires.size(); wireIndex++) {
            CircuitGraph.CircuitWires wire = rawWires.get(wireIndex);
            if (wire == null) {
                continue;
            }
            String wireNo = "W" + (wireIndex + 1);
            Endpoint source = resolveEndpoint(wire.getSource(), wire.getTarget(), hingeNodeInstance, pluginPinInstance);
            Endpoint target = resolveEndpoint(wire.getTarget(), wire.getSource(), hingeNodeInstance, pluginPinInstance);
            if (source == null || target == null) {
                warnings.add("导线端点缺失已跳过: " + wireNo);
                continue;
            }

            LineAttribute line = wire.getLineAttribute();
            String definition = line == null ? null : line.getDefinition();
            String color = line == null ? null : line.getColor();
            BigDecimal area = line == null ? null : line.getArea();

            // 每端独立携带功能；旧格式未提供端点定义时，继续使用历史整线定义。
            String sourceDefinition = wire.getSource().getDefinition() == null ? definition : wire.getSource().getDefinition();
            String targetDefinition = wire.getTarget().getDefinition() == null ? definition : wire.getTarget().getDefinition();
            String sourcePort = attachPort(nodeById.get(source.nodeId()), source, sourceDefinition);
            String targetPort = attachPort(nodeById.get(target.nodeId()), target, targetDefinition);

            wires.add(new LayoutWire(wireNo, source.nodeId(), target.nodeId(),
                    sourcePort, targetPort, definition, color, area, false));
        }

        // ---------- 7. 拆分出的圆点依次串联（等电位） ----------
        // 只连相邻两个圆点，因此串联线永远是一条链：n 个圆点 n-1 条线，
        // 不会出现「首尾再连一条」把绞接点接成环的形态（环会让等电位结构无法判定方向）。
        for (Map<String, String> instanceByNeighbour : hingeNodeInstance.values()) {
            List<String> instanceIds = new ArrayList<>(instanceByNeighbour.values());
            for (int i = 1; i < instanceIds.size(); i++) {
                wires.add(new LayoutWire(SERIAL_WIRE_PREFIX + instanceIds.get(i),
                        instanceIds.get(i - 1), instanceIds.get(i),
                        null, null, null, null, null, true));
            }
        }

        // ---------- 7.5 端点缺失告警（避免静默丢线） ----------
        // 导线端点引用的节点 id 必须在 nodeById 中存在，否则下游引擎会悄悄丢弃该导线。
        // 这里先预警，便于定位连接关系异常；不抛异常、不改行为。
        for (LayoutWire wire : wires) {
            if (!nodeById.containsKey(wire.getSourceId()) || !nodeById.containsKey(wire.getTargetId())) {
                warnings.add("导线端点节点缺失已跳过: " + wire.getSourceId() + " -> " + wire.getTargetId());
            }
        }

        // ---------- 8. 端口分组求解 ----------
        resolvePortGroups(nodes, wires);

        return new LayoutInput(nodes, wires, warnings, graph.getVehicleModelId());
    }

    // ------------------------------------------------------------------ 节点构建

    private void addNode(List<LayoutNode> nodes, Map<String, LayoutNode> nodeById,
                         String id, String type, String name,
                         String splitOriginId, String pluginGroupKey, boolean synthetic) {
        addNode(nodes, nodeById, id, type, name, splitOriginId, pluginGroupKey, null, synthetic);
    }

    private void addNode(List<LayoutNode> nodes, Map<String, LayoutNode> nodeById,
                         String id, String type, String name,
                         String splitOriginId, String pluginGroupKey, Integer pluginPin, boolean synthetic) {
        String shape = LayoutConstants.shapeOf(type);
        double[] size = LayoutConstants.sizeOf(shape);
        String label = resolveLabel(shape, name);
        LayoutNode node = new LayoutNode(id, type, shape, label, size[0], size[1],
                LayoutConstants.bandOf(type, name), pluginGroupKey, pluginPin, splitOriginId, synthetic);
        nodes.add(node);
        nodeById.put(id, node);
    }

    /**
     * 节点显示文本。
     *
     * <p>对接插件的 label 就是它的 {@code nodeName}（= 前端「节点属性 - 名称」），
     * 仅在 nodeName 缺失时回退到 {@link #pluginPairName} 得到的插件对名，
     * 绞接点是无字圆形，保险丝盒在缺名时用固定文案。
     */
    private String resolveLabel(String shape, String name) {
        if (LayoutConstants.SHAPE_HINGE.equals(shape)) {
            // 拆分实例的 name = 原编号（参考图：绞接点编号标在圆点旁）；未拆分保持无字圆形
            return isBlank(name) ? "" : name.trim();
        }
        if (isBlank(name)) {
            return LayoutConstants.SHAPE_FUSE_BOX.equals(shape) ? "保险丝盒" : "";
        }
        return name.trim();
    }

    // ------------------------------------------------------------------ 端口

    /**
     * 在节点上挂载导线端点对应的端口。
     *
     * @return 端口 id；绞接点无端口时返回 null
     */
    private String attachPort(LayoutNode node, Endpoint endpoint, String definition) {
        if (node == null || node.isPortless()) {
            return null;
        }
        String pinNo = firstNonBlank(endpoint.pinNo(), endpoint.pin(), node.getId());
        String group = groupOfPinMark(endpoint.pin());

        if (node.isTerminal()) {
            // 技能文档：同一 pin 连接桩上的端口不去重 —— 每根导线独占端口 pinNo_N
            String portId = pinNo + "_" + (node.getPorts().size() + 1);
            node.appendPort(portId, pinNo, definition, group);
            return portId;
        }
        // 普通节点 / 接地节点：按 pinNo 去重
        node.port(pinNo, pinNo, definition, group);
        return pinNo;
    }

    /**
     * 输入 pin 标记 → 端口分组硬约束。
     *
     * <p>沿用既有约定：{@code L}=上侧→{@code top}、{@code R}=下侧→{@code bottom}，
     * 纯数字为对接插件针脚，留给二着色求解。
     *
     * <p><b>2026-09-29 扩展</b>：额外识别一批<b>无歧义的竖直</b>拼写
     * （{@code top/up/u/t}、{@code bottom/down/d/b}）作为硬约束。刻意<b>不</b>把
     * {@code left/right} 之类的文本映射为硬约束 —— 对接插件连接桩（校验 rule 3 与前端
     * 插件符号）只支持上下，若把插件端点的 pin 文本误判为左右会直接让产物过不了闸门；
     * 左右方向一律由 {@code CircuitLayoutEngine#refinePortGroups} 按最终几何确定。
     *
     * @param pin 端口 pin 标记
     * @return {@code top} / {@code bottom} / null（null 表示交给二着色 / 几何定向）
     */
    private String groupOfPinMark(String pin) {
        if (pin == null) {
            return null;
        }
        String mark = pin.trim().toLowerCase(Locale.ROOT);
        return switch (mark) {
            case "l", "top", "up" -> LayoutConstants.GROUP_TOP;
            case "r", "bottom", "down" -> LayoutConstants.GROUP_BOTTOM;
            default -> null;
        };
    }

    // ------------------------------------------------------------------ 端口分组二着色

    /**
     * 求解所有端口的 top/bottom 分组。
     *
     * <p>约束来自「同一条导线两端分组必须相反」。已知标记（L/R）作为种子先传播，
     * 余下的自由端口逐个取 top 再传播 —— 顺序固定，因此结果可复现。
     * <p>无向图存在奇环时二着色不可能，此处保留先到的赋值并记 warning：图仍能出，
     * 只是那条导线会斜连，而不是整次生成失败。
     */
    private void resolvePortGroups(List<LayoutNode> nodes, List<LayoutWire> wires) {
        Map<String, LayoutNode.Port> portByKey = new LinkedHashMap<>();
        for (LayoutNode node : nodes) {
            for (LayoutNode.Port port : node.getPorts()) {
                portByKey.put(portKey(node.getId(), port.getId()), port);
            }
        }
        if (portByKey.isEmpty()) {
            return;
        }

        Map<String, List<String>> adjacency = new HashMap<>();
        for (LayoutWire wire : wires) {
            String a = portKey(wire.getSourceId(), wire.getSourcePortId());
            String b = portKey(wire.getTargetId(), wire.getTargetPortId());
            if (a == null || b == null || a.equals(b)) {
                continue;
            }
            adjacency.computeIfAbsent(a, k -> new ArrayList<>()).add(b);
            adjacency.computeIfAbsent(b, k -> new ArrayList<>()).add(a);
        }

        Set<String> assigned = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        // 种子：已有硬约束（L/R）的端口
        for (Map.Entry<String, LayoutNode.Port> entry : portByKey.entrySet()) {
            if (entry.getValue().hasGroup()) {
                assigned.add(entry.getKey());
                queue.add(entry.getKey());
            }
        }
        spread(queue, assigned, portByKey, adjacency);
        // 余下自由端口：按端口 id 顺序确定性地赋初值
        for (Map.Entry<String, LayoutNode.Port> entry : portByKey.entrySet()) {
            if (assigned.contains(entry.getKey())) {
                continue;
            }
            entry.getValue().setGroup(LayoutConstants.GROUP_TOP);
            assigned.add(entry.getKey());
            queue.add(entry.getKey());
            spread(queue, assigned, portByKey, adjacency);
        }

        // 说明：此处不校验「两端同侧」。二着色阶段尚无坐标，自由端口只能取确定性初值，
        // 同侧是常态；真正的冲突判定放到 CircuitLayoutEngine#refinePortGroups 之后按最终几何复检。
    }

    private void spread(Deque<String> queue, Set<String> assigned,
                        Map<String, LayoutNode.Port> portByKey, Map<String, List<String>> adjacency) {
        while (!queue.isEmpty()) {
            String currentKey = queue.poll();
            LayoutNode.Port current = portByKey.get(currentKey);
            if (current == null) {
                continue;
            }
            String opposite = oppositeOf(current.getGroup());
            for (String neighbourKey : adjacency.getOrDefault(currentKey, List.of())) {
                if (!assigned.add(neighbourKey)) {
                    continue;
                }
                LayoutNode.Port neighbour = portByKey.get(neighbourKey);
                if (neighbour == null) {
                    continue;
                }
                neighbour.setGroup(opposite);
                queue.add(neighbourKey);
            }
        }
    }

    private static String oppositeOf(String group) {
        return LayoutConstants.GROUP_TOP.equals(group) ? LayoutConstants.GROUP_BOTTOM : LayoutConstants.GROUP_TOP;
    }

    private static String portKey(String nodeId, String portId) {
        return nodeId == null || portId == null ? null : nodeId + "|" + portId;
    }

    // ------------------------------------------------------------------ 端点解析

    /**
     * 解析后的导线端点。
     */
    private record Endpoint(String nodeId, String pin, String pinNo) {
    }

    /**
     * 解析端点：把绞接点 / 对接插件 id 替换为拆分后的实例 id。
     *
     * <p>对接插件按 pin 拆桩（键 = 物理 pin）；绞接点按**对端节点**拆圆点
     * （键 = 导线另一端的 nodeNo）：同一个节点接出来的多根导线因此落在同一个圆点上，
     * 一根导线也不会横跨两个圆点。两者都是预扫描出的映射，同一份输入永远得到同一份结果。
     *
     * @param other 这根导线另一端的端点；绞接点侧靠它定位到「属于哪个节点」的圆点
     */
    private Endpoint resolveEndpoint(CircuitGraph.PinDTO pin,
                                     CircuitGraph.PinDTO other,
                                     Map<String, Map<String, String>> hingeNodeInstance,
                                     Map<String, Map<String, String>> pluginPinInstance) {
        if (pin == null || isBlank(pin.getNodeNo())) {
            return null;
        }
        String nodeNo = pin.getNodeNo().trim();
        Map<String, String> instanceByPin = pluginPinInstance.get(nodeNo);
        if (instanceByPin != null) {
            // 对接插件已按 pin 拆桩：端点落到该 pin 对应的连接桩实例上（键与 collectPluginPin 一致）
            nodeNo = instanceByPin.getOrDefault(pluginPinKey(pin), instanceByPin.values().iterator().next());
        } else {
            Map<String, String> hingeInstanceByNeighbour = hingeNodeInstance.get(nodeNo);
            if (hingeInstanceByNeighbour != null) {
                // 绞接点已按节点拆分：圆点由对端节点决定
                String neighbour = other == null || isBlank(other.getNodeNo()) ? null : other.getNodeNo().trim();
                String instanceId = neighbour == null ? null : hingeInstanceByNeighbour.get(neighbour);
                // 对端缺失/对端也是同一个绞接点时兜底落到首圆点：宁可挤，也不丢线
                nodeNo = instanceId != null ? instanceId : hingeInstanceByNeighbour.values().iterator().next();
            }
        }
        return new Endpoint(nodeNo, pin.getPin(), pin.getPinNo());
    }

    /**
     * 收集绞接点接入的<b>节点</b>（对端 nodeNo，按首次出现顺序去重）。
     *
     * <p>统计口径是「多少个节点接上来」，不是「多少根导线」：同一个设备接两根线过来
     * 仍然是 1 个节点。判断拆分与否、以及拆分后划给哪个圆点，都用这张表。
     */
    private void collectHingeNeighbour(Map<String, List<String>> hingeNeighbours,
                                       CircuitGraph.PinDTO self, CircuitGraph.PinDTO other,
                                       Map<String, String> typeByNode) {
        if (self == null || isBlank(self.getNodeNo())) {
            return;
        }
        String hingeId = self.getNodeNo().trim();
        if (!TYPE_HINGE.equals(typeByNode.get(hingeId)) || other == null || isBlank(other.getNodeNo())) {
            return;
        }
        String neighbourId = other.getNodeNo().trim();
        // 自环导线（两端都是同一个绞接点）不构成「接入节点」
        if (hingeId.equals(neighbourId)) {
            return;
        }
        List<String> neighbours = hingeNeighbours.computeIfAbsent(hingeId, k -> new ArrayList<>());
        if (!neighbours.contains(neighbourId)) {
            neighbours.add(neighbourId);
        }
    }

    private void collectTerminalLabel(Map<String, String> label, CircuitGraph.PinDTO pin,
                                      Map<String, String> typeByNode) {        if (pin == null || isBlank(pin.getNodeNo())) {
            return;
        }
        String nodeNo = pin.getNodeNo().trim();
        if (!TYPE_PLUGIN.equals(typeByNode.get(nodeNo)) || label.containsKey(nodeNo)) {
            return;
        }
        label.put(nodeNo, pluginPairName(nodeNo));
    }

    /**
     * 插件节点的名称**回退值**：插件对名。
     *
     * <p><b>正常路径不走这里</b>：对接插件的名称真源是 {@code CircuitGraph.nodes[].nodeName}
     * （由 {@code CircuitWiresServiceImpl#setPluginVertexAttribute} 按连接符口径生成，
     * 如 {@code CN08 IP69}），它直接进 {@code nodes[].label}，即前端「节点属性 - 名称」。
     * 本方法只在 nodeName 缺失（补建的合成节点等）时兜底，避免插件节点出现空名称。
     *
     * <p>回退值取 nodeNo 去掉末尾 {@code -针脚} 段：{@code CN08《IP69-26} → {@code CN08《IP69}；
     * 已按 pin 拆桩的共享 nodeNo 末尾没有 {@code -针脚} 段（形如 {@code CN08《IP69}），原样返回。
     * 注意这里的连接符仍是 {@code 《}（引擎侧拿不到 DB 的 connector_symbol），
     * 与 nodeName 的空格口径不同 —— 仅在回退场景可见。
     *
     * @param nodeNo 节点编号，可为空
     * @return 插件对名；末尾无 {@code -纯数字} 段时原样返回
     */
    private static String pluginPairName(String nodeNo) {
        String text = nodeNo == null ? "" : nodeNo.trim();
        int idx = text.lastIndexOf('-');
        if (idx <= 0 || idx == text.length() - 1) {
            return text;
        }
        String tail = text.substring(idx + 1);
        return tail.chars().allMatch(Character::isDigit) ? text.substring(0, idx) : text;
    }

    // ------------------------------------------------------------------ 对接插件拆桩

    /**
     * 收集某对接插件在 wires 里实际出现过的 pin（按首次出现顺序，去重）。
     *
     * <p>pin 文本取 {@code pinNo}，为空时退回 {@code pin}；两者都空则不参与拆分。
     */
    private void collectPluginPin(Map<String, List<String>> pluginPins, CircuitGraph.PinDTO pin,
                                  Map<String, String> typeByNode) {
        if (pin == null || isBlank(pin.getNodeNo())) {
            return;
        }
        String nodeNo = pin.getNodeNo().trim();
        if (!TYPE_PLUGIN.equals(typeByNode.get(nodeNo))) {
            return;
        }
        String key = pluginPinKey(pin);
        if (key.isEmpty()) {
            return;
        }
        List<String> pins = pluginPins.computeIfAbsent(nodeNo, k -> new ArrayList<>());
        if (!pins.contains(key)) {
            pins.add(key);
        }
    }

    /** 端点的 pin 文本：优先 pinNo，退回 pin。 */
    private static String pinKey(CircuitGraph.PinDTO pin) {
        return firstNonBlank(pin.getPinNo(), pin.getPin(), "");
    }

    /**
     * 对接插件端点的分组键：**优先取 {@code pin}（物理针脚），而不是 {@code pinNo}**。
     *
     * <p>2026-09-17 修的真实缺陷：对接插件的节点 id 形如 {@code CN08《IP69-26}，
     * 末尾那段就是 {@code pin}（26）；而 {@code pinNo} 是**按侧**命名的针脚名
     * ——A 侧 {@code CN08-26}、B 侧 {@code IP69-26}。同一个物理针脚的两根导线因此落到两个键上，
     * 被拆成两个互不相连的连接桩（用户反馈「一个针脚变成两个桩」）。
     *
     * <p>改用 {@code pin} 后，一个 nodeNo 只对应一个键 → 不触发拆桩，
     * 两侧导线都挂到同一个桩上，桩本身就成了连接上下的连接桩。
     * <p>注意：{@code pinNo} 只作为 {@code pin} 缺失时的兜底，别换回 pinNo 优先后会重现该缺陷。
     */
    private static String pluginPinKey(CircuitGraph.PinDTO pin) {
        return firstNonBlank(pin.getPin(), pin.getPinNo(), "");
    }

    /**
     * 按 pin 编号升序排列（技能文档「组内按 pin 数字升序连续排列」）。
     *
     * <p>取 pin 文本末尾的数字段比较；无数字的一律排在最后，同号保持原有顺序，
     * 因此排序结果只取决于输入顺序，可复现。
     */
    private static List<String> sortPins(List<String> pins) {
        List<String> sorted = new ArrayList<>(pins);
        sorted.sort(Comparator.comparingInt(LayoutNormalizer::trailingNumber)
                .thenComparingInt(pins::indexOf));
        return sorted;
    }

    /** pin 文本末尾的数字段；没有数字返回 {@link Integer#MAX_VALUE}。 */
    private static int trailingNumber(String text) {
        if (text == null) {
            return Integer.MAX_VALUE;
        }
        int end = text.length();
        int start = end;
        while (start > 0 && Character.isDigit(text.charAt(start - 1))) {
            start--;
        }
        if (start == end) {
            return Integer.MAX_VALUE;
        }
        try {
            return Integer.parseInt(text.substring(start, end));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    /** 拆桩实例 id 不能与已有节点 id 冲突，冲突时追加序号。 */
    private static String uniqueNodeId(Map<String, String> typeByNode, String candidate) {
        String id = candidate;
        int suffix = 1;
        while (typeByNode.containsKey(id)) {
            id = candidate + "_" + (suffix++);
        }
        return id;
    }

    // ------------------------------------------------------------------ 类型推断

    /**
     * 节点类型：声明值优先，缺失时按编号规则推断。
     */
    private String resolveType(String declaredType, String nodeNo) {
        return isBlank(declaredType) ? inferType(nodeNo) : declaredType.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 按编号推断类型（技能文档「输入规则 1」）。
     *
     * <p>{@code SP_} → hinge；{@code X_Y_数字} → plugin；其余 → component。
     * 注意：补建节点**一律不推断为 partial_component** —— 该类型无法由编号推断，
     * 只能以输入显式给出的 type 为准。
     */
    private String inferType(String nodeNo) {
        if (nodeNo == null) {
            return TYPE_COMPONENT;
        }
        String id = nodeNo.trim();
        if (id.toUpperCase(Locale.ROOT).startsWith(HINGE_PREFIX)) {
            return TYPE_HINGE;
        }
        return pluginGroupKeyOf(id) == null ? TYPE_COMPONENT : TYPE_PLUGIN;
    }

    /**
     * 对接插件标识：形如 {@code IC90M_IC90F_1} 时返回 {@code IC90M_IC90F}，否则 null。
     *
     * <p>判定要求"末段为纯数字且至少还有一段"。与
     * {@link com.forcartech.model.dto.graph.x6.X6Node#pluginGroupKey()} 实现一致，两处需同步。
     */
    private static String pluginGroupKeyOf(String id) {
        if (id == null) {
            return null;
        }
        int idx = id.lastIndexOf('_');
        if (idx <= 0 || idx == id.length() - 1) {
            return null;
        }
        String pin = id.substring(idx + 1);
        return pin.chars().allMatch(Character::isDigit) ? id.substring(0, idx) : null;
    }

    private static Integer pluginPinOf(String id) {
        String key = pluginGroupKeyOf(id);
        if (key == null) {
            return null;
        }
        try {
            return Integer.valueOf(id.substring(key.length() + 1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ 小工具

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (!isBlank(value)) {
                return value.trim();
            }
        }
        return "";
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
