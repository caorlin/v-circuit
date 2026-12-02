package com.forcartech.model.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Locale;

/**
 * 语义聚类键枚举（SEMANTIC 策略使用）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 键优先级：{@link #HARNESS_GROUP} &gt; {@link #MODULE} &gt; {@link #PREFIX} &gt; {@link #CONNECTED}。
 * <p>{@link #normalize(String)}：trim + 转小写；未知 / 空 → {@link #CONNECTED}。
 * <p><b>命名消歧</b>：{@code harnessGroup} 指前端<i>手画线束组</i>（边 {@code data.harnessId}），
 * 与改名后的电源节点无关。
 */
@Getter
@RequiredArgsConstructor
public enum SplitSemanticKeyEnum {

    /** 手画线束组（边 data.harnessId） */
    HARNESS_GROUP("harnessGroup"),
    /** 模块码（边 data.moduleCode） */
    MODULE("module"),
    /** 元件编号前缀 */
    PREFIX("prefix"),
    /** 线路连接关系（连通分量兜底） */
    CONNECTED("connected");

    /** 语义键取值 */
    private final String key;

    /**
     * 归一化：trim + 小写；未知 / 空 → {@link #CONNECTED}。
     *
     * <p>兼容请求侧简写 {@code harness} 与枚举键 {@code harnessGroup}。
     *
     * @param raw 原始语义键
     * @return 匹配的枚举（永不为 null）
     */
    public static SplitSemanticKeyEnum normalize(String raw) {
        if (raw == null) {
            return CONNECTED;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        return switch (key) {
            case "harness", "harnessgroup", "harness_group" -> HARNESS_GROUP;
            case "module" -> MODULE;
            case "prefix" -> PREFIX;
            default -> CONNECTED;
        };
    }
}
