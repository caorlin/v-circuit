package com.forcartech.common.core.split.gate;

/**
 * 闸门上下文 · 本次调用 ThreadLocal（服务 §2.3.3、S8）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 由 {@code AiPlanPlanner} 在调用 Agent 前置入、{@code finally} 清除。
 * {@code /ai} 为同步调用 → 单线程安全。
 */
public final class SplitPlanGateContextHolder {

    private static final ThreadLocal<SplitPlanGateContext> HOLDER = new ThreadLocal<>();

    private SplitPlanGateContextHolder() {
    }

    /**
     * 置入上下文。
     */
    public static void set(SplitPlanGateContext context) {
        HOLDER.set(context);
    }

    /**
     * 取当前上下文（可能为 null）。
     */
    public static SplitPlanGateContext current() {
        return HOLDER.get();
    }

    /**
     * 清除（必须在 {@code finally} 调用，避免线程池串味）。
     */
    public static void clear() {
        HOLDER.remove();
    }
}
