package com.forcartech.model.enums;

import java.util.Locale;

/**
 * 拆分策略枚举（L1 分派 + L3 校验）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description
 * <ul>
 *   <li>{@link #KEYWORD} / {@link #SEMANTIC}：本轮已实现；</li>
 *   <li>{@link #POWER_RAIL} / {@link #CONTAINER} / {@link #AI_PLAN}：<b>M2/M3 预留</b>，
 *       枚举值存在但 L3 分派时判为「不支持」。</li>
 * </ul>
 * {@link #normalize(String)}：trim + 转大写；未知 / 空返回 {@code null}。
 */
public enum SplitStrategyEnum {

    /** 关键词 + 回路追踪 */
    KEYWORD,
    /** 属性聚类 */
    SEMANTIC,
    /** 供电轨策略（M2 预留） */
    POWER_RAIL,
    /** 保险丝盒容器策略（M2 预留） */
    CONTAINER,
    /** AI 计划层（M3 预留） */
    AI_PLAN,
    /** 功能系统（M4）：用户/AI 给「系统名 + 关键词」，公共节点纳入不穿透，按功能归属分组 */
    FUNCTION;

    /**
     * 归一化：trim + 大写；未知 / 空返回 null。
     *
     * @param raw 原始策略字符串
     * @return 匹配的枚举；无法匹配返回 null
     */
    public static SplitStrategyEnum normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String key = raw.trim().toUpperCase(Locale.ROOT);
        if (key.isEmpty()) {
            return null;
        }
        for (SplitStrategyEnum value : values()) {
            if (value.name().equals(key)) {
                return value;
            }
        }
        return null;
    }
}
