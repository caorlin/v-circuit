package com.forcartech.ai.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forcartech.model.dto.graph.x6.ValidationError;
import com.forcartech.model.dto.graph.x6.ValidationReport;
import com.forcartech.model.dto.graph.x6.X6Edge;
import com.forcartech.model.dto.graph.x6.X6Graph;
import com.forcartech.model.dto.graph.x6.X6JsonCodec;
import com.forcartech.model.dto.graph.x6.X6Label;
import com.forcartech.model.dto.graph.x6.X6Node;
import com.forcartech.model.dto.graph.x6.X6PortItem;
import com.forcartech.model.dto.graph.x6.X6Terminal;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 电路图 AntV X6 JSON 校验器（设计文档 §3.2）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description
 * <p><b>双入口，一份实现</b>：
 * <ul>
 *   <li>① 代码闸门 —— {@link #validate(String)}，落库前直接调用，不依赖模型自觉；</li>
 *   <li>② Agent 工具 —— {@link #validateJson(String, ToolContext)}，让模型有机会自修正。</li>
 * </ul>
 * <p>规则 8（几何重叠/端口对齐）按设计文档 §3.2.2 本期不实现，由后续确定性布局保证。
 */
@Component
public class CircuitGraphJsonValidatorTool implements BaseTool {

    /** 单个响应最大错误数，避免错误清单过长反过来污染提示词 */
    private static final int MAX_ERRORS = 50;

    /** 端口分组只允许 top / bottom */
    private static final Set<String> ALLOWED_PORT_GROUPS = Set.of("top", "bottom");

    /** 无端口的 shape：不参与端口规则 */
    private static final Set<String> PORTLESS_SHAPES = Set.of("circle", "fuse-box");

    private final X6JsonCodec codec;

    public CircuitGraphJsonValidatorTool(ObjectMapper objectMapper) {
        this.codec = new X6JsonCodec(objectMapper);
    }

    /**
     * 复用同一份容错解析实现，供代码闸门 / 自审循环使用，避免逻辑漂移。
     */
    public X6JsonCodec codec() {
        return codec;
    }

    @Tool(name = "validateCircuitGraphJson",
            description = """
                    校验电路图 AntV X6 JSON 是否合规，返回含错误定位的报告。
                    返回格式：{"valid":true/false,"errors":[{"rule":N,"path":"$.nodes[12]...","msg":"...","expected":"..."}]}
                    当 valid=false 时，请按 errors[].path 指出的位置做最小改动后重新提交校验。
                    """)
    public ValidationReport validateJson(
            @ToolParam(description = "待校验的 AntV X6 电路图 JSON 字符串") String x6Json,
            ToolContext context) {
        return validate(x6Json);
    }

    /**
     * 规则实现（闸门与工具共用）。
     *
     * @param x6Json 模型输出的原始字符串，允许带 ``` 围栏或前后寒暄
     * @return 校验报告，永不为 null
     */
    public ValidationReport validate(String x6Json) {
        List<ValidationError> errors = new ArrayList<>();

        // ---- rule 0：容错解析 ----
        Optional<JsonNode> treeOpt = codec.readTreeLenient(x6Json);
        if (treeOpt.isEmpty()) {
            return ValidationReport.fail(List.of(ValidationError.of(0, "$",
                    "无法解析为 JSON（已尝试剥离代码块围栏）", "{\"nodes\":[...],\"edges\":[...]}")));
        }
        JsonNode tree = treeOpt.get();

        // ---- rule 1：nodes / edges 非空且类型正确 ----
        if (!isNonEmptyArray(tree.get("nodes"))) {
            errors.add(ValidationError.of(1, "$.nodes", "nodes 必须是至少包含一个元素的数组"));
        }
        if (!isNonEmptyArray(tree.get("edges"))) {
            errors.add(ValidationError.of(1, "$.edges", "edges 必须是至少包含一个元素的数组"));
        }
        if (!errors.isEmpty()) {
            return ValidationReport.fail(cap(errors));
        }

        Optional<X6Graph> graphOpt = codec.toGraph(tree);
        if (graphOpt.isEmpty()) {
            return ValidationReport.fail(List.of(ValidationError.of(0, "$",
                    "nodes/edges 元素结构无法解析为节点或边对象", "\"nodes\":[{\"id\":\"..\",\"shape\":\"..\"}]")));
        }
        X6Graph graph = graphOpt.get();

        Map<String, Integer> nodeIndexById = indexNodes(graph);
        Map<String, X6Node> nodeById = graph.nodeById();

        rule2EdgeEndpointsExist(graph, nodeIndexById, errors);
        rule3PortsTopBottom(graph, errors);
        rule4PortPinNoPresent(graph, errors);
        rule5DefinitionLabels(graph, nodeById, errors);
        rule6NoArrow(graph, errors);
        rule7PluginGrouped(graph, errors);

        return errors.isEmpty() ? ValidationReport.ok() : ValidationReport.fail(cap(errors));
    }

    // ------------------------------------------------------------------ rule 2

    /**
     * 每条边的两端 cell 必须能在 nodes 中找到。
     */
    private void rule2EdgeEndpointsExist(X6Graph graph, Map<String, Integer> nodeIndexById, List<ValidationError> errors) {
        List<X6Edge> edges = graph.edges();
        for (int i = 0; i < edges.size(); i++) {
            X6Edge edge = edges.get(i);
            if (edge == null) {
                errors.add(ValidationError.of(2, "$.edges[" + i + "]", "边对象为空"));
                continue;
            }
            checkEndpoint(2, "$.edges[" + i + "].source.cell", edge.source(), nodeIndexById, errors);
            checkEndpoint(2, "$.edges[" + i + "].target.cell", edge.target(), nodeIndexById, errors);
        }
    }

    private void checkEndpoint(int rule, String path, X6Terminal terminal,
                              Map<String, Integer> nodeIndexById, List<ValidationError> errors) {
        if (terminal == null || isBlank(terminal.cell())) {
            errors.add(ValidationError.of(rule, path, "边端点缺少 cell"));
            return;
        }
        if (!nodeIndexById.containsKey(terminal.cell())) {
            errors.add(ValidationError.of(rule, path, "引用了不存在的节点",
                    "nodes[].id 需包含 " + terminal.cell()));
        }
    }

    // ------------------------------------------------------------------ rule 3

    /**
     * 对接插件节点的全部连接桩必须位于 top / bottom。
     */
    /**
     * 连接桩只允许 top/bottom —— 对接插件是硬约束（前端插件符号只支持上下、每个 pin 必须有桩），
     * 其余带端口形状同样成立（端口契约：SKILL.md「阶段四：端口取反」只有 top/bottom）。
     *
     * <p>2026-10-13 从「只校验对接插件」扩到全形状：元件上的左右桩会渲染到框的侧边
     * （用户截图反馈 CN04 挂在元件左边缘），而闸门此前放行了这类产物。
     * 无端口形状（{@code circle}）不参与；对接插件额外要求端口条目非空。
     */
    private void rule3PortsTopBottom(X6Graph graph, List<ValidationError> errors) {
        List<X6Node> nodes = graph.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            X6Node node = nodes.get(i);
            if (node == null || "circle".equals(node.normalizedShape())) {
                continue;
            }
            boolean terminal = "circuit-terminal".equals(node.normalizedShape());
            List<X6PortItem> items = node.ports().items();
            if (terminal && items.isEmpty()) {
                errors.add(ValidationError.of(3, "$.nodes[" + i + "].ports.items",
                        "对接插件节点缺少端口条目", "每个 pin 一个 ports.items 条目"));
                continue;
            }
            for (int j = 0; j < items.size(); j++) {
                X6PortItem item = items.get(j);
                String group = item == null ? "" : X6Node.normalizeGroup(item.group());
                if (!ALLOWED_PORT_GROUPS.contains(group)) {
                    errors.add(ValidationError.of(3, "$.nodes[" + i + "].ports.items[" + j + "].group",
                            "连接桩必须在 top/bottom", "top 或 bottom"));
                }
            }
        }
    }

    // ------------------------------------------------------------------ rule 4

    /**
     * 端口必须能显示 pinNo。
     *
     * <p>约定说明：前端把端口条目 {@code id} 直接画成框外的连接桩编号（pinNo 即 id），
     * 因此"pinNo 必填"落地为：{@code pinNo} 字段或 {@code id} 至少有一个非空。二者都空才算违规。
     */
    private void rule4PortPinNoPresent(X6Graph graph, List<ValidationError> errors) {
        List<X6Node> nodes = graph.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            X6Node node = nodes.get(i);
            if (node == null || PORTLESS_SHAPES.contains(node.normalizedShape())) {
                continue;
            }
            List<X6PortItem> items = node.ports().items();
            for (int j = 0; j < items.size(); j++) {
                X6PortItem item = items.get(j);
                if (item == null || (isBlank(item.pinNo()) && isBlank(item.id()))) {
                    errors.add(ValidationError.of(4, "$.nodes[" + i + "].ports.items[" + j + "].pinNo",
                            "端口缺少 pinNo", "形如 CN08_1 的针脚编号"));
                }
            }
        }
    }

    // ------------------------------------------------------------------ rule 5

    /**
     * 功能定义为可选标注，已有定义应显示在端口处，边标签用于线色和线径。
     */
    private void rule5DefinitionLabels(X6Graph graph, Map<String, X6Node> nodeById, List<ValidationError> errors) {
        List<X6Edge> edges = graph.edges();
        for (int i = 0; i < edges.size(); i++) {
            X6Edge edge = edges.get(i);
            if (edge == null) {
                continue;
            }
            X6Terminal source = edge.source();
            X6Terminal target = edge.target();
            if (source == null || target == null) {
                continue;
            }

            X6Node sourceNode = nodeById.get(source.cell());
            X6Node targetNode = nodeById.get(target.cell());
            X6PortItem sourcePort = sourceNode == null || isBlank(source.port())
                    ? null : sourceNode.findPort(source.port()).orElse(null);
            X6PortItem targetPort = targetNode == null || isBlank(target.port())
                    ? null : targetNode.findPort(target.port()).orElse(null);
            String sourceDefinition = sourcePort == null ? "" : trimToEmpty(sourcePort.definition());
            String targetDefinition = targetPort == null ? "" : trimToEmpty(targetPort.definition());

            // definition 不得出现在 labels 中（labels 只放线色/线径）—— 所有边都适用
            for (int k = 0; k < edge.labels().size(); k++) {
                X6Label label = edge.labels().get(k);
                String text = label == null ? "" : label.text();
                if (text.isEmpty()) {
                    continue;
                }
                if (containsDefinition(text, sourceDefinition) || containsDefinition(text, targetDefinition)) {
                    errors.add(ValidationError.of(5, "$.edges[" + i + "].labels[" + k + "].attrs.label.text",
                            "定义文本不得写入边标签，边标签只放线色/线径", "如「蓝色 0.35」"));
                }
            }
        }
    }

    private boolean containsDefinition(String labelText, String definition) {
        return !definition.isEmpty() && labelText.contains(definition);
    }

    // ------------------------------------------------------------------ rule 6

    /**
     * 所有导线无箭头。
     */
    private void rule6NoArrow(X6Graph graph, List<ValidationError> errors) {
        List<X6Edge> edges = graph.edges();
        for (int i = 0; i < edges.size(); i++) {
            X6Edge edge = edges.get(i);
            if (edge == null || edge.attrs() == null || edge.attrs().line() == null) {
                continue;
            }
            if (edge.attrs().line().hasArrow()) {
                errors.add(ValidationError.of(6, "$.edges[" + i + "].attrs.line.targetMarker",
                        "导线不允许带箭头", "null"));
            }
        }
    }

    // ------------------------------------------------------------------ rule 7

    /**
     * 对接插件同组垂直聚拢、组内 pin 升序。
     *
     * <p>判定逻辑复用 {@link X6Graph#firstGroupingIssue()}：仅在节点带坐标时校验，
     * 设计文档允许"模型不出坐标、由后端确定性布局"，此时自动跳过。
     */
    private void rule7PluginGrouped(X6Graph graph, List<ValidationError> errors) {
        graph.firstGroupingIssue().ifPresent(issue ->
                errors.add(ValidationError.of(7, "$.nodes[" + issue.nodeIndex() + "]",
                        issue.msg(), issue.expected())));
    }

    // ------------------------------------------------------------------ 工具方法

    private Map<String, Integer> indexNodes(X6Graph graph) {
        Map<String, Integer> index = new HashMap<>();
        List<X6Node> nodes = graph.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            X6Node node = nodes.get(i);
            if (node != null && !isBlank(node.id())) {
                index.putIfAbsent(node.id(), i);
            }
        }
        return index;
    }

    private List<ValidationError> cap(List<ValidationError> errors) {
        return errors.size() <= MAX_ERRORS ? errors : new ArrayList<>(errors.subList(0, MAX_ERRORS));
    }

    private static boolean isNonEmptyArray(JsonNode node) {
        return node != null && node.isArray() && !node.isEmpty();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String trimToEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
