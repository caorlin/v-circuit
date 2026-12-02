package com.forcartech.common.core.split.model;

import java.util.List;

/**
 * AI 原始计划（<b>种子版</b>，服务 §2.2.1、§5.3）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description AI 只出种子（关键词 / 元件号 / 回路单元号），<b>绝不直接给 id 全集</b>：
 * {nodeIds}/{edgeIds} 不在契约内，给了也一律忽略（由 {@code SplitPlanJsonParser} 不解析、{@code SeedExpander}
 * 确定性展开）。{@code key} 由后端重编为 {@code ai:<下标>}，不信 AI 给的 key。
 * @param parts      分区种子列表（保序）
 * @param notes      全局说明
 * @param confidence 置信度（0~1，可空）
 */
public record AiPlanDraft(List<Part> parts, List<String> notes, Double confidence) {

    /**
     * 紧凑构造器：列表兜底不可变。
     */
    public AiPlanDraft {
        parts = parts == null ? List.of() : List.copyOf(parts);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    /**
     * 分区种子。
     *
     * @param key    AI 给的键（后端忽略并重编）
     * @param name   组名
     * @param basis  分组依据（恒 AI计划）
     * @param seeds  三类种子
     * @param reason 分组理由
     */
    public record Part(String key, String name, String basis, Seeds seeds, String reason) {
    }

    /**
     * 三类种子。
     *
     * @param keywords 关键词种子
     * @param nodeNos  元件号种子
     * @param units    回路单元号种子（{@code U{k}}）
     */
    public record Seeds(List<String> keywords, List<String> nodeNos, List<String> units) {

        /**
         * 紧凑构造器：列表兜底不可变。
         */
        public Seeds {
            keywords = keywords == null ? List.of() : List.copyOf(keywords);
            nodeNos = nodeNos == null ? List.of() : List.copyOf(nodeNos);
            units = units == null ? List.of() : List.copyOf(units);
        }
    }
}
