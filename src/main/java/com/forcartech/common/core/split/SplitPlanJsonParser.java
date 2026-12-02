package com.forcartech.common.core.split;

import com.fasterxml.jackson.databind.JsonNode;
import com.forcartech.common.core.split.model.AiPlanDraft;
import com.forcartech.model.dto.graph.x6.X6JsonCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 容错解析模型输出 → {@link AiPlanDraft}（服务 §2.2.1、S10）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 剥 ``` 围栏，复用 {@code X6JsonCodec.readTreeLenient}。只解析契约内字段：
 * {@code parts[].{key,name,basis,seeds{keywords,nodeNos,units},reason}} / {@code notes} / {@code confidence}。
 * <b>不解析任何 id 字段</b>（{@code nodeIds}/{@code edgeIds} 一律忽略），防编造 id（S10）。
 * 解析失败抛 {@link IllegalArgumentException}，由自审循环兜 {@code parseFailed}。
 */
public final class SplitPlanJsonParser {

    private SplitPlanJsonParser() {
    }

    /**
     * 容错解析计划 JSON。
     *
     * @param raw 模型原始输出（允许带围栏/寒暄）
     * @return 种子版计划
     * @throws IllegalArgumentException 无法解析 / 顶层非对象
     */
    public static AiPlanDraft parseLenient(String raw) {
        Optional<JsonNode> treeOpt = X6JsonCodec.defaults().readTreeLenient(raw);
        if (treeOpt.isEmpty() || treeOpt.get() == null || !treeOpt.get().isObject()) {
            throw new IllegalArgumentException("无法解析为 JSON 计划（已尝试剥离代码块围栏）");
        }
        JsonNode tree = treeOpt.get();

        List<AiPlanDraft.Part> parts = new ArrayList<>();
        JsonNode partsNode = tree.get("parts");
        if (partsNode != null && partsNode.isArray()) {
            for (JsonNode part : partsNode) {
                if (part == null || !part.isObject()) {
                    continue;
                }
                parts.add(new AiPlanDraft.Part(
                        text(part, "key"),
                        text(part, "name"),
                        text(part, "basis"),
                        parseSeeds(part.get("seeds")),
                        text(part, "reason")));
            }
        }

        return new AiPlanDraft(parts, stringList(tree.get("notes")), number(tree.get("confidence")));
    }

    /**
     * 解析三类种子（只认 keywords/nodeNos/units）。
     */
    private static AiPlanDraft.Seeds parseSeeds(JsonNode seedsNode) {
        if (seedsNode == null || !seedsNode.isObject()) {
            return new AiPlanDraft.Seeds(List.of(), List.of(), List.of());
        }
        return new AiPlanDraft.Seeds(
                stringList(seedsNode.get("keywords")),
                stringList(seedsNode.get("nodeNos")),
                stringList(seedsNode.get("units")));
    }

    /**
     * 读字符串数组（跳过空/非值节点），保序。
     */
    private static List<String> stringList(JsonNode node) {
        List<String> list = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return list;
        }
        for (JsonNode item : node) {
            if (item != null && item.isValueNode() && !item.asText().isBlank()) {
                list.add(item.asText());
            }
        }
        return list;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.isValueNode() ? value.asText() : null;
    }

    private static Double number(JsonNode node) {
        return node != null && node.isNumber() ? node.asDouble() : null;
    }
}
