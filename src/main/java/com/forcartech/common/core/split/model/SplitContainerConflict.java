package com.forcartech.common.core.split.model;

import java.util.List;

/**
 * 拆分中立模型 · 保险丝盒被拆散冲突（L1）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 盒内元件落到 2 个以上分区时的一条告知项（不是待裁决项）。
 * @param containerId    盒子节点 id
 * @param containerLabel 盒子展示名
 * @param nodeCount      盒内元件总数
 * @param groupKeys      盒内元件落到的分区 key（顺序与最终 groups 一致）
 * @param groupNames     对应分区名（与 groupKeys 一一对应）
 * @param sampleLabels   盒内元件展示名（≤5）
 */
public record SplitContainerConflict(String containerId, String containerLabel, int nodeCount,
                                     List<String> groupKeys, List<String> groupNames, List<String> sampleLabels) {
}
