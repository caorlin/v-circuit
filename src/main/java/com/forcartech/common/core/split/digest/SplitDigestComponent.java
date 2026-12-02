package com.forcartech.common.core.split.digest;

/**
 * 摘要 · 元件项（服务 §2.1.1）。
 *
 * @author zyj
 * @date 2026/9/24
 * @param no         元件编号（{@code data.componentNumber}，退回 id）
 * @param name       元件名（{@code data.name}）
 * @param type       类型（{@code data.type}，退回归一后 shape）
 * @param harnessId  所属手画线束分组 id（可空）
 * @param moduleCode 模块码（{@code data.moduleCode}，退回编号前缀）
 * @param prefix     元件编号前缀（连续字母，如 {@code D8040 → D}）
 */
public record SplitDigestComponent(String no, String name, String type,
                                   String harnessId, String moduleCode, String prefix) {
}
