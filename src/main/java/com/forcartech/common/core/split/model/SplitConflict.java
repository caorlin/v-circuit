package com.forcartech.common.core.split.model;

import java.util.List;

/**
 * 拆分中立模型 · 跨规则冲突（L1）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 同一元件被多条规则命中时的裁决结果；{@code ownerKey}/{@code ownerName} 指向胜出规则。
 * @param nodeId    冲突元件 id
 * @param label     冲突元件展示名
 * @param hits      命中明细
 * @param ownerKey  裁决后归属分组 key
 * @param ownerName 裁决后归属分组名
 */
public record SplitConflict(String nodeId, String label, List<Hit> hits, String ownerKey, String ownerName) {

    /**
     * 命中明细。
     *
     * @param keyword   命中的关键词
     * @param ruleIndex 规则下标（原始规则下标）
     * @param ruleName  规则名
     */
    public record Hit(String keyword, int ruleIndex, String ruleName) {
    }
}
