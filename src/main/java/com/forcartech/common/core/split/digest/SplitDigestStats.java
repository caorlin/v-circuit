package com.forcartech.common.core.split.digest;

/**
 * 摘要 · 统计段（服务 §2.1.1、S9）。
 *
 * @author zyj
 * @date 2026/9/24
 * @param nodes       参与分组的元件数（剔除容器盒与电源图元后）
 * @param edges       边（导线）总数
 * @param units       回路单元数
 * @param harnesses   手画线束分组数（边 {@code data.harnessId} 去重）
 * @param moduleCodes 模块码数（元件 {@code moduleCode} 去重）
 * @param powers      电源图元数（电源节点 + 电源框）
 * @param grounds     搭铁数
 */
public record SplitDigestStats(int nodes, int edges, int units, int harnesses,
                               int moduleCodes, int powers, int grounds) {
}
