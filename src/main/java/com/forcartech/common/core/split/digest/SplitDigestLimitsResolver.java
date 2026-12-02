package com.forcartech.common.core.split.digest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * {@code digest-max-nodes} 推导（服务 §2.1.3、S9）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 纯函数、零 DB：历史图规模由调用方以 {@code List<Integer>} 注入（单测不查库）。
 * <ul>
 *   <li>{@code configured > 0} → 原值，来源 {@code config:circuit.split.ai.digest-max-nodes}；</li>
 *   <li>无历史 → 回退值，来源 {@code default (no history)}；</li>
 *   <li>有历史 → 升序取第 {@code ceil(0.75*n)-1} 个（p75），就近取整到 100，
 *       来源 {@code p75 of N historical diagrams}。</li>
 * </ul>
 */
public final class SplitDigestLimitsResolver {

    /** 配置来源文案（与接口文档/S9 一致） */
    public static final String SOURCE_CONFIG = "config:circuit.split.ai.digest-max-nodes";
    /** 回退来源文案（与接口文档/S9 一致） */
    public static final String SOURCE_DEFAULT = "default (no history)";

    private SplitDigestLimitsResolver() {
    }

    /**
     * 解析结果。
     *
     * @param maxNodes 节点上限
     * @param source   来源文案
     */
    public record Resolved(int maxNodes, String source) {
    }

    /**
     * 解析 {@code digest-max-nodes}。
     *
     * @param historicalNodeCounts 历史图节点数（只读列表，可为 null/空）
     * @param configured           配置值（&gt;0 直接用）
     * @param fallback             无历史时的回退上限
     * @return 解析结果（含来源）
     */
    public static Resolved resolve(List<Integer> historicalNodeCounts, int configured, int fallback) {
        if (configured > 0) {
            return new Resolved(configured, SOURCE_CONFIG);
        }
        if (historicalNodeCounts == null || historicalNodeCounts.isEmpty()) {
            return new Resolved(fallback, SOURCE_DEFAULT);
        }
        int p75 = percentile(historicalNodeCounts, 75);
        int value = roundToNearest100(p75);
        return new Resolved(value, "p75 of " + historicalNodeCounts.size() + " historical diagrams");
    }

    /**
     * 分位数（升序取第 {@code ceil(p/100*n)-1} 个，下标收口在 {@code [0,n-1]}）。
     */
    static int percentile(List<Integer> values, int p) {
        List<Integer> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        int idx = (int) Math.ceil(p / 100.0 * n) - 1;
        if (idx < 0) {
            idx = 0;
        }
        if (idx > n - 1) {
            idx = n - 1;
        }
        return sorted.get(idx);
    }

    /**
     * 就近取整到 100（「上下取整」= 四舍五入到最近的百位）。
     */
    static int roundToNearest100(int value) {
        return (int) (Math.round(value / 100.0) * 100);
    }
}
