package com.forcartech.common.core.split.digest;

import com.forcartech.common.config.CircuitSplitProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 摘要 · 工程预算快照（服务 §2.1.2、S9）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 全部标注为「工程预算」，可配、可审计；{@code truncated} 由 {@code SplitDigestBuilder}
 * 按实际是否超限回填。{@code false} 表示本次未降为样本。
 * @param digestMaxNodes      摘要节点上限（已由 {@code SplitDigestLimitsResolver} 解析）
 * @param digestMaxNodesSource 上限来源文案（{@code config:...} / {@code p75 of N ...} / {@code default (no history)}）
 * @param sampleComponents    元件样本上限
 * @param sampleWires         单元线号样本上限
 * @param sampleUnits         超限时单元样本上限
 * @param blockSize           一级分块阈值
 * @param truncated           是否已降为样本/分块
 */
public record SplitDigestLimits(int digestMaxNodes, String digestMaxNodesSource, int sampleComponents,
                                int sampleWires, int sampleUnits, int blockSize, boolean truncated) {

    /**
     * 由配置 + 已解析的 {@code digest-max-nodes} 构造快照。
     *
     * <p>⚠ 相对架构 §3.1 的 {@code from(Ai, String source)}：本实现改为接收
     * {@link SplitDigestLimitsResolver.Resolved}，因为 {@code digestMaxNodes=0} 时真实上限由分位推导得出，
     * 只传 {@code source} 会丢失推导值（文档内部不一致，已在回传说明）。
     *
     * @param ai       配置（工程预算各项）
     * @param resolved 已解析的节点上限与来源
     * @return 预算快照
     */
    public static SplitDigestLimits from(CircuitSplitProperties.Ai ai, SplitDigestLimitsResolver.Resolved resolved) {
        CircuitSplitProperties.Ai cfg = ai == null ? new CircuitSplitProperties.Ai() : ai;
        return new SplitDigestLimits(resolved.maxNodes(), resolved.source(),
                cfg.getDigestSampleComponents(), cfg.getDigestSampleWires(), cfg.getDigestSampleUnits(),
                cfg.getDigestBlockSize(), false);
    }

    /**
     * 回填 {@code truncated}（超限标记），返回新快照（不变性）。
     */
    public SplitDigestLimits withTruncated(boolean truncated) {
        return new SplitDigestLimits(digestMaxNodes, digestMaxNodesSource, sampleComponents,
                sampleWires, sampleUnits, blockSize, truncated);
    }

    /**
     * 序列化到 {@code provenance.params} 的同源快照（保序）。
     */
    public Map<String, Object> toParams() {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("digestMaxNodes", digestMaxNodes);
        params.put("digestMaxNodesSource", digestMaxNodesSource);
        params.put("sampleComponents", sampleComponents);
        params.put("sampleWires", sampleWires);
        params.put("sampleUnits", sampleUnits);
        params.put("blockSize", blockSize);
        params.put("truncated", truncated);
        return params;
    }
}
