package com.forcartech.common.core.split.digest;

import java.util.List;

/**
 * 摘要 · 回路单元项（服务 §2.1.1、§2.2.3）。
 *
 * @author zyj
 * @date 2026/9/24
 * @param id              单元编号（后端确定性编号 {@code U1..Un}，保 {@code circuitUnits()} 源序）
 * @param size            单元节点数
 * @param boundaryA       追到的电源边界（形如「电源框 BAT1」，可空）
 * @param boundaryB       追到的搭铁边界（形如「搭铁 G2」，可空）
 * @param wireSamples     线号样本（≤ {@code digest-sample-wires}）
 * @param sampleComponents 元件样本
 */
public record SplitDigestUnit(String id, int size, String boundaryA, String boundaryB,
                              List<String> wireSamples, List<String> sampleComponents) {

    /**
     * 紧凑构造器：列表兜底不可变。
     */
    public SplitDigestUnit {
        wireSamples = wireSamples == null ? List.of() : List.copyOf(wireSamples);
        sampleComponents = sampleComponents == null ? List.of() : List.copyOf(sampleComponents);
    }
}
