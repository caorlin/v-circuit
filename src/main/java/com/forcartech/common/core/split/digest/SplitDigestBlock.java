package com.forcartech.common.core.split.digest;

/**
 * 摘要 · 分块表项（服务 S9，超限才出现）。
 *
 * @author zyj
 * @date 2026/9/24
 * @param key   块键（{@code harnessGroup:<id>} / {@code moduleCode:<码>}）
 * @param level 分块层级（{@code harness} / {@code module}）
 * @param nodes 块内节点数
 */
public record SplitDigestBlock(String key, String level, int nodes) {
}
