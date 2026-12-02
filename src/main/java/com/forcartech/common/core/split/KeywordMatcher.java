package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 拆分中立模型 · 关键词匹配器（L0，服务 I3、P0-13、防漂移 §4.4/§4.5）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 纯静态工具：
 * <ul>
 *   <li>{@link #normalize(String)}：trim；<b>含中文原样</b>，非中文转大写（{@link Locale#ROOT}）；</li>
 *   <li>{@link #keywordFieldsOf(SplitNode)}：字段白名单，顺序即优先级
 *       {@code data.componentNumber} → {@code data.name} → {@code data.label}；</li>
 *   <li>{@link #matchScore(String, SplitNode)}：0 = 不匹配，1 = 包含，2 = 完全等于；无相似度/正则/模糊。</li>
 * </ul>
 */
public final class KeywordMatcher {

    private KeywordMatcher() {
    }

    /**
     * 归一化：trim；含中文原样、非中文转大写。
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return "";
        }
        return containsCjk(text) ? text : text.toUpperCase(Locale.ROOT);
    }

    /**
     * 关键词匹配字段白名单（顺序即优先级）。
     *
     * @return 非空的字段值列表；顺序 componentNumber → name → label
     */
    public static List<String> keywordFieldsOf(SplitNode node) {
        List<String> fields = new ArrayList<>();
        if (node == null) {
            return fields;
        }
        addIfNotNull(fields, node.componentNumber());
        addIfNotNull(fields, node.name());
        addIfNotNull(fields, node.label());
        return fields;
    }

    /**
     * 关键词匹配打分。
     *
     * @param keyword 关键词
     * @param node    待匹配节点
     * @return 2 = 完全等于（任一白名单字段）；1 = 包含；0 = 不匹配
     */
    public static int matchScore(String keyword, SplitNode node) {
        String kw = normalize(keyword);
        if (kw.isEmpty() || node == null) {
            return 0;
        }
        int best = 0;
        for (String field : keywordFieldsOf(node)) {
            String value = normalize(field);
            if (value.isEmpty()) {
                continue;
            }
            if (value.equals(kw)) {
                // 完全等于优先，直接返回最高档
                return 2;
            }
            if (value.contains(kw)) {
                best = 1;
            }
        }
        return best;
    }

    private static void addIfNotNull(List<String> list, String value) {
        if (value != null && !value.isBlank()) {
            list.add(value);
        }
    }

    /**
     * 是否含 CJK 统一表意文字（含扩展 A）。
     */
    private static boolean containsCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= '\u4E00' && c <= '\u9FFF') || (c >= '\u3400' && c <= '\u4DBF')) {
                return true;
            }
        }
        return false;
    }
}
