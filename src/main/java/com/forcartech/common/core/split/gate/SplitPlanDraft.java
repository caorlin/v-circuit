package com.forcartech.common.core.split.gate;

import com.forcartech.common.core.split.model.SplitGroupDraft;

import java.util.List;

/**
 * 闸门输入 · 待校验计划草案（服务 §2.3.3，S8）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 承载<b>展开后</b>的分区（每个分区已含 {@code nodeIds/edgeIds}），是 G1–G6 的唯一输入形态；
 * 双入口（代码闸门 {@code SplitPlanGateTool.validate} 与 {@code @Tool validateSplitPlan}）共用它，
 * 从而共用同一份 G1–G6 实现。
 * <p>⚠ 该类型在架构 §3.1 类清单中被方法签名引用但未单列（{@code SplitPlanGate.validate(SplitPlanDraft,...)}），
 * 本实现补上其定义，见回传说明。
 * @param parts 展开后的分区草案（保序）
 */
public record SplitPlanDraft(List<SplitGroupDraft> parts) {

    /**
     * 紧凑构造器：列表兜底不可变。
     */
    public SplitPlanDraft {
        parts = parts == null ? List.of() : List.copyOf(parts);
    }

    /**
     * 便捷构造。
     */
    public static SplitPlanDraft of(List<SplitGroupDraft> parts) {
        return new SplitPlanDraft(parts);
    }
}
