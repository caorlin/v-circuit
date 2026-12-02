package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Optional;

/**
 * X6 JSON 容错解析 / 序列化（解决 P1「假失败」）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description
 * <p>设计文档 §3.2.3 与 §3.5 均需要"剥壳解析"，此处收敛为唯一实现，避免校验器与自审循环各写一套导致逻辑漂移。
 * <p>相比设计文档的 {@code indexOf('{') … lastIndexOf('}')}，这里改用**括号配对扫描**（跳过字符串内的括号与转义），
 * 可正确处理"模型在 JSON 后面又补了一句带 } 的说明"这类输出。
 */
public class X6JsonCodec {

    private final ObjectMapper objectMapper;

    public X6JsonCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
    }

    /**
     * 独立可用实例（单元测试 / 非 Spring 场景）。
     */
    public static X6JsonCodec defaults() {
        return new X6JsonCodec(new ObjectMapper());
    }

    public ObjectMapper objectMapper() {
        return objectMapper;
    }

    /**
     * 容错读取 JSON 树：剥 ``` 围栏 → 消除 BOM → 扫描首个完整 JSON 对象 → 解析。
     *
     * @param raw 模型原始输出，可为 null
     * @return 解析失败返回 {@link Optional#empty()}（对应 rule=0 错误）
     */
    public Optional<JsonNode> readTreeLenient(String raw) {
        String text = extractJsonText(raw);
        if (text == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readTree(text));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /**
     * 严格读取：不做任何剥壳，入参必须本身就是合法 JSON（用于内部已规范化的字符串）。
     */
    public Optional<JsonNode> readTreeStrict(String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readTree(json));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /**
     * JSON 树 → 强类型 X6Graph。
     */
    public Optional<X6Graph> toGraph(JsonNode tree) {
        if (tree == null || !tree.isObject()) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.treeToValue(tree, X6Graph.class));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /**
     * 一步完成：容错解析 → 强类型对象。
     */
    public Optional<X6Graph> parseLenient(String raw) {
        return readTreeLenient(raw).flatMap(this::toGraph);
    }

    /**
     * X6Graph → 紧凑 JSON 字符串。
     */
    public String toJson(X6Graph graph) {
        try {
            return objectMapper.writeValueAsString(graph);
        } catch (Exception e) {
            throw new IllegalStateException("X6Graph 序列化失败", e);
        }
    }

    /**
     * 剥壳并截取首个完整 JSON 对象/数组。
     *
     * @return 找不到完整 JSON 时返回 null
     */
    public String extractJsonText(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.replace("\uFEFF", "").trim();
        if (text.isEmpty()) {
            return null;
        }
        // 1) 剥 ```json ... ``` 围栏（大小写、语言标记、无换行等情况都兜住）
        if (text.startsWith("```")) {
            int nl = text.indexOf('\n');
            text = nl > 0 ? text.substring(nl + 1) : text.substring(3);
            int fence = text.lastIndexOf("```");
            if (fence >= 0) {
                text = text.substring(0, fence);
            }
            text = text.trim();
        }
        // 2) 从首个 { 或 [ 起做括号配对
        int start = -1;
        char open = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{' || c == '[') {
                start = i;
                open = c;
                break;
            }
        }
        if (start < 0) {
            return null;
        }
        int end = findBalancedEnd(text, start, open);
        return end < 0 ? null : text.substring(start, end + 1);
    }

    /**
     * 从 start（字符为 open）起找到配对的闭括号下标；字符串内的括号与转义不计数。
     *
     * @return 未闭合返回 -1
     */
    private int findBalancedEnd(String text, int start, char open) {
        char close = open == '{' ? '}' : ']';
        int depth = 0;
        boolean inString = false;
        boolean escape = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escape) {
                    escape = false;
                } else if (c == '\\') {
                    escape = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == open) {
                depth++;
            } else if (c == close) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }
}
