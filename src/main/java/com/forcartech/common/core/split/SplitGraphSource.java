package com.forcartech.common.core.split;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitNode;
import com.forcartech.common.core.split.model.SplitPort;
import com.forcartech.model.dto.graph.x6.X6JsonCodec;
import com.forcartech.model.dto.graph.x6.X6Node;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 拆分中立模型 · 双形态读取器（L0）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 把 {@code diagram_json} 的两种形态抹平成中立模型，并在回写时保持与源图<b>同形态</b>：
 * <ul>
 *   <li><b>形态 A</b>：{@code {nodes:[...], edges|wires:[...]}}，节点无 {@code data}（后端出图产物）；</li>
 *   <li><b>形态 B</b>：{@code {cells:[...]}}，节点/边混在一个扁平数组里，节点带 {@code data}（前端画布保存）。</li>
 * </ul>
 * 判定节点 vs 边：{@code has("source")||has("target")||has("from")||has("to")} 即边。
 * <p>确定性（I10）：节点用 {@code LinkedHashMap} 保源顺序，边用 {@code ArrayList} 保源顺序。
 * <p>这里的 {@code parse} 只做「结构抹平 + 确定性」，「是不是电源」等语义一律交给
 * {@link SplitPowerIndex}（I2 唯一真源）。
 * <p>M2（2026-09-24）新增可选<b>语义补充载体</b> {@link SplitSemanticSupplement}（不可变）：由 L3 回查
 * {@code circuit_wires} 产出，喂给 {@code SEMANTIC} 的 {@code module}/{@code harness} 键。
 * <b>待「图元 ↔ 清单项」映射问题解决后由 L3 填充</b>（见
 * {@code docs/split/M2-拆分功能-架构设计.md §5.5 与 §12 Q2}）——这是<b>预留注入点</b>，不是死代码。
 * {@code parse(json)} 行为<b>逐字节不变</b>（{@code supplement = empty()}）。
 */
public final class SplitGraphSource {

    /** 形态：{@code {nodes, edges|wires}} */
    public static final String FORM_NODES = "nodes";
    /** 形态：{@code {cells}} */
    public static final String FORM_CELLS = "cells";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String form;
    private final JsonNode layoutNode;
    private final JsonNode manualSizesNode;
    private final LinkedHashMap<String, SplitNode> nodes;
    private final List<SplitEdge> edges;
    private final JsonNode raw;
    /** 形态 A 的边数组键名（{@code edges} / {@code wires}），回写时保留原名，不改结构 */
    private final String edgeKey;
    /** 语义补充载体（不可变；未注入时为 {@link SplitSemanticSupplement#empty()}） */
    private final SplitSemanticSupplement supplement;

    private SplitGraphSource(String form, JsonNode layoutNode, JsonNode manualSizesNode,
                             LinkedHashMap<String, SplitNode> nodes, List<SplitEdge> edges,
                             JsonNode raw, String edgeKey, SplitSemanticSupplement supplement) {
        this.form = form;
        this.layoutNode = layoutNode;
        this.manualSizesNode = manualSizesNode;
        this.nodes = nodes;
        this.edges = edges;
        this.raw = raw;
        this.edgeKey = edgeKey;
        this.supplement = supplement == null ? SplitSemanticSupplement.empty() : supplement;
    }

    /**
     * 双形态解析（服务 I10、双形态一致性、I13）。
     *
     * @param diagramJson 父图 {@code diagram_json}（可带 ``` 围栏，走容错解析）
     * @return 中立模型
     * @throws BusinessException 解析失败 / 顶层不是 JSON 对象时抛 {@code 40000 该电路图还没有内容，无法拆分}
     */
    public static SplitGraphSource parse(String diagramJson) {
        return parse(diagramJson, SplitSemanticSupplement.empty());
    }

    /**
     * 双形态解析（带语义补充载体）。
     *
     * @param diagramJson 父图 {@code diagram_json}
     * @param supplement  语义补充载体（{@code null} 视作空表）
     * @return 中立模型
     * @throws BusinessException 解析失败 / 顶层不是 JSON 对象时抛 {@code 40000 该电路图还没有内容，无法拆分}
     */
    public static SplitGraphSource parse(String diagramJson, SplitSemanticSupplement supplement) {
        Optional<JsonNode> treeOpt = X6JsonCodec.defaults().readTreeLenient(diagramJson);
        if (treeOpt.isEmpty() || treeOpt.get() == null || treeOpt.get().isNull() || !treeOpt.get().isObject()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "该电路图还没有内容，无法拆分");
        }
        JsonNode tree = treeOpt.get();

        LinkedHashMap<String, SplitNode> nodes = new LinkedHashMap<>();
        List<SplitEdge> edges = new ArrayList<>();
        String form;
        String edgeKey = "edges";

        boolean cellsForm = tree.has("cells") && tree.get("cells").isArray();
        if (cellsForm) {
            form = FORM_CELLS;
            JsonNode cells = tree.get("cells");
            // 第一趟：节点（保序）
            for (JsonNode cell : cells) {
                if (cell == null || !cell.isObject() || isEdge(cell)) {
                    continue;
                }
                SplitNode node = toNode(cell);
                if (node.id() != null && !node.id().isBlank()) {
                    nodes.putIfAbsent(node.id(), node);
                }
            }
            // 第二趟：边（保序）
            for (JsonNode cell : cells) {
                if (cell == null || !cell.isObject() || !isEdge(cell)) {
                    continue;
                }
                edges.add(toEdge(cell, edges.size()));
            }
        } else {
            form = FORM_NODES;
            JsonNode rawNodes = tree.get("nodes");
            if (rawNodes != null && rawNodes.isArray()) {
                for (JsonNode rawNode : rawNodes) {
                    if (rawNode == null || !rawNode.isObject()) {
                        continue;
                    }
                    SplitNode node = toNode(rawNode);
                    if (node.id() != null && !node.id().isBlank()) {
                        nodes.putIfAbsent(node.id(), node);
                    }
                }
            }
            JsonNode rawEdges = tree.get("edges");
            if (rawEdges != null && rawEdges.isArray()) {
                edgeKey = "edges";
            } else {
                rawEdges = tree.get("wires");
                if (rawEdges != null && rawEdges.isArray()) {
                    edgeKey = "wires";
                } else {
                    rawEdges = null;
                }
            }
            if (rawEdges != null) {
                for (JsonNode rawEdge : rawEdges) {
                    if (rawEdge == null || !rawEdge.isObject()) {
                        continue;
                    }
                    edges.add(toEdge(rawEdge, edges.size()));
                }
            }
        }

        return new SplitGraphSource(form, tree.get("layout"), tree.get("manualSizes"),
                nodes, edges, tree, edgeKey, supplement);
    }

    /**
     * 携带语义补充载体，<b>返回新实例</b>（不变性；不修改当前实例）。
     *
     * <p>{@code parse(json)} 得到的实例 {@code supplement()} 恒为 {@link SplitSemanticSupplement#empty()}；
     * L3 只在 {@code SEMANTIC} 策略下用本方法注入补充表。
     *
     * @param supplement 语义补充载体（{@code null} 视作空表）
     * @return 携带该载体的新实例
     */
    public SplitGraphSource withSupplement(SplitSemanticSupplement supplement) {
        return new SplitGraphSource(form, layoutNode, manualSizesNode, nodes, edges, raw, edgeKey, supplement);
    }

    /**
     * 语义补充载体（未注入时为 {@link SplitSemanticSupplement#empty()}）。
     */
    public SplitSemanticSupplement supplement() {
        return supplement;
    }

    /**
     * 按 id 取中立节点。
     */
    public SplitNode node(String id) {
        return id == null ? null : nodes.get(id);
    }

    /**
     * 节点 map（保源顺序）。
     */
    public Map<String, SplitNode> nodeMap() {
        return nodes;
    }

    /**
     * 节点列表（保源顺序）。
     */
    public List<SplitNode> nodes() {
        return new ArrayList<>(nodes.values());
    }

    /**
     * 边列表（保源顺序）。
     */
    public List<SplitEdge> edges() {
        return edges;
    }

    /**
     * 形态：{@code "nodes"} / {@code "cells"}。
     */
    public String form() {
        return form;
    }

    /**
     * 顶层 {@code layout}（源图有才非空）。
     */
    public JsonNode layoutNode() {
        return layoutNode;
    }

    /**
     * 顶层 {@code manualSizes}（源图有才非空）。
     */
    public JsonNode manualSizesNode() {
        return manualSizesNode;
    }

    /**
     * 是否 {@code cells} 形态。
     */
    public boolean isCellsForm() {
        return FORM_CELLS.equals(form);
    }

    /**
     * 与源图同形态回写（服务 I9、双形态一致性）。
     *
     * @param outNodes 目标节点（除源节点外，可含跨区端子 / 盒副本等新生成节点）
     * @param outEdges 目标边
     * @return JSON 字符串；顶层 {@code layout}/{@code manualSizes} 原样带出
     */
    public String writeBack(List<SplitNode> outNodes, List<SplitEdge> outEdges) {
        return writeBack(outNodes, outEdges, manualSizesNode);
    }

    /**
     * 与源图同形态回写，{@code manualSizes} 可被覆盖（切图侧用于过滤到本分区）。
     *
     * @param outNodes      目标节点
     * @param outEdges      目标边
     * @param manualSizes   覆盖的 {@code manualSizes}；{@code null}/空对象则不输出该字段
     * @return JSON 字符串；顶层 {@code layout} 原样带出
     */
    public String writeBack(List<SplitNode> outNodes, List<SplitEdge> outEdges, JsonNode manualSizes) {
        ObjectNode root = raw != null && raw.isObject()
                ? ((ObjectNode) raw).deepCopy()
                : MAPPER.createObjectNode();

        List<SplitNode> safeNodes = outNodes == null ? List.of() : outNodes;
        List<SplitEdge> safeEdges = outEdges == null ? List.of() : outEdges;

        if (isCellsForm()) {
            ArrayNode cells = MAPPER.createArrayNode();
            for (SplitNode node : safeNodes) {
                cells.add(cellJson(node));
            }
            for (SplitEdge edge : safeEdges) {
                cells.add(edgeJson(edge));
            }
            root.set("cells", cells);
            root.remove("nodes");
            root.remove("edges");
            root.remove("wires");
        } else {
            ArrayNode nodeArr = MAPPER.createArrayNode();
            for (SplitNode node : safeNodes) {
                nodeArr.add(cellJson(node));
            }
            root.set("nodes", nodeArr);
            ArrayNode edgeArr = MAPPER.createArrayNode();
            for (SplitEdge edge : safeEdges) {
                edgeArr.add(edgeJson(edge));
            }
            root.set(edgeKey, edgeArr);
            root.remove("cells");
            if ("wires".equals(edgeKey)) {
                root.remove("edges");
            } else {
                root.remove("wires");
            }
        }

        // manualSizes 过滤后带出；一个都没有时不输出该字段
        if (manualSizes != null && manualSizes.isObject() && !manualSizes.isEmpty()) {
            root.set("manualSizes", manualSizes.deepCopy());
        } else {
            root.remove("manualSizes");
        }
        return root.toString();
    }

    // ------------------------------------------------------------------ 内部：写

    /**
     * 节点 → cell JSON：以 {@code raw} 为骨架，坐标按中立模型的 x/y 写回。
     */
    private ObjectNode cellJson(SplitNode node) {
        ObjectNode cell = node.raw() != null && node.raw().isObject()
                ? ((ObjectNode) node.raw()).deepCopy()
                : MAPPER.createObjectNode();
        if (!cell.hasNonNull("id") && node.id() != null) {
            cell.put("id", node.id());
        }
        if (node.x() != null && node.y() != null) {
            ObjectNode pos = MAPPER.createObjectNode();
            pos.put("x", node.x());
            pos.put("y", node.y());
            cell.set("position", pos);
        }
        if (node.width() != null && node.height() != null) {
            ObjectNode size = MAPPER.createObjectNode();
            size.put("width", node.width());
            size.put("height", node.height());
            cell.set("size", size);
        }
        return cell;
    }

    /**
     * 边 → cell JSON：以 {@code raw} 为骨架，端点<b>未被改写时原样带出</b>。
     *
     * <p>手画线束的边端点是坐标 {@code {x,y}}，T 形接线的边端点是「另一条边 + anchor」，
     * 这两种都不能被压成 {@code {"cell":null}} —— 否则回写后线束边失去位置、整束线废掉。
     */
    private ObjectNode edgeJson(SplitEdge edge) {
        ObjectNode cell = edge.raw() != null && edge.raw().isObject()
                ? ((ObjectNode) edge.raw()).deepCopy()
                : MAPPER.createObjectNode();
        boolean fromTo = cell.has("from") || cell.has("to");
        String sourceKey = fromTo ? "from" : "source";
        String targetKey = fromTo ? "to" : "target";
        if (edge.endpointsRewritten()) {
            cell.set(sourceKey, endpointJson(edge.sourceCell(), edge.sourcePort()));
            cell.set(targetKey, endpointJson(edge.targetCell(), edge.targetPort()));
            return cell;
        }
        if (edge.sourceRaw() != null && !edge.sourceRaw().isNull()) {
            cell.set(sourceKey, edge.sourceRaw().deepCopy());
        } else {
            cell.set(sourceKey, endpointJson(edge.sourceCell(), edge.sourcePort()));
        }
        if (edge.targetRaw() != null && !edge.targetRaw().isNull()) {
            cell.set(targetKey, edge.targetRaw().deepCopy());
        } else {
            cell.set(targetKey, endpointJson(edge.targetCell(), edge.targetPort()));
        }
        return cell;
    }

    private ObjectNode endpointJson(String cell, String port) {
        ObjectNode ep = MAPPER.createObjectNode();
        ep.put("cell", cell);
        if (port != null && !port.isEmpty()) {
            ep.put("port", port);
        }
        return ep;
    }

    // ------------------------------------------------------------------ 内部：读

    /**
     * 判定「节点 vs 边」（防漂移 §4.1）。
     */
    private static boolean isEdge(JsonNode cell) {
        return cell.has("source") || cell.has("target") || cell.has("from") || cell.has("to");
    }

    private static SplitNode toNode(JsonNode rawNode) {
        String shape = text(rawNode, "shape");
        JsonNode data = rawNode.get("data");
        Double x = null;
        Double y = null;
        JsonNode pos = rawNode.get("position");
        if (pos != null && pos.isObject()) {
            x = asDouble(pos.get("x"));
            y = asDouble(pos.get("y"));
        }
        Double width = null;
        Double height = null;
        JsonNode size = rawNode.get("size");
        if (size != null && size.isObject()) {
            width = asDouble(size.get("width"));
            height = asDouble(size.get("height"));
        }
        return new SplitNode(
                text(rawNode, "id"),
                shape,
                X6Node.normalizeShape(shape),
                text(rawNode, "label"),
                text(data, "name"),
                text(data, "componentNumber"),
                text(data, "type"),
                x, y, width, height,
                parsePorts(rawNode.get("ports")),
                rawNode);
    }

    private static SplitEdge toEdge(JsonNode rawEdge, int index) {
        String id = text(rawEdge, "id");
        if (id == null || id.isBlank()) {
            // 形态 A 的后端产物边没有 id：按源顺序合成，保证 __split_stub__ 命名确定
            id = "e" + index;
        }
        JsonNode sourceEp = rawEdge.get("source");
        if (sourceEp == null || sourceEp.isNull()) {
            sourceEp = rawEdge.get("from");
        }
        JsonNode targetEp = rawEdge.get("target");
        if (targetEp == null || targetEp.isNull()) {
            targetEp = rawEdge.get("to");
        }
        String[] source = endpoint(sourceEp);
        String[] target = endpoint(targetEp);
        return SplitEdge.of(
                id,
                source == null ? null : source[0], source == null ? null : source[1],
                target == null ? null : target[0], target == null ? null : target[1],
                rawEdge.get("labels"),
                rawEdge.get("attrs"),
                rawEdge.get("connector"),
                rawEdge,
                sourceEp, targetEp);
    }

    /**
     * 端点解析：支持 {@code "<id>"} 字符串与 {@code {cell, port}} 对象两种。
     *
     * <p>坐标端点（{@code {x,y}}，手画线束的两端）解析成 {@code {null, null}} —— 它不接任何 cell，
     * 归属只能按「整束」处理，见 {@link SplitPowerIndex} 的供电束判定。
     *
     * @return {@code [cell, port]}；无法解析返回 null
     */
    private static String[] endpoint(JsonNode ep) {
        if (ep == null || ep.isNull()) {
            return null;
        }
        if (ep.isValueNode()) {
            return new String[]{ep.asText(), null};
        }
        if (ep.isObject()) {
            String cell = text(ep, "cell");
            if (cell == null) {
                cell = text(ep, "id");
            }
            return new String[]{cell, text(ep, "port")};
        }
        return null;
    }

    private static List<SplitPort> parsePorts(JsonNode ports) {
        List<SplitPort> result = new ArrayList<>();
        if (ports == null || ports.isNull()) {
            return result;
        }
        JsonNode items = ports.isArray() ? ports : ports.get("items");
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            if (item == null || !item.isObject()) {
                continue;
            }
            result.add(new SplitPort(
                    text(item, "id"),
                    text(item, "group"),
                    text(item, "definition"),
                    text(item, "pinNo")));
        }
        return result;
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return value.isValueNode() ? value.asText() : null;
    }

    private static Double asDouble(JsonNode node) {
        return node != null && node.isNumber() ? node.asDouble() : null;
    }
}
