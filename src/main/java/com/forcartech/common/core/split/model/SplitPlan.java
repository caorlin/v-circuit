package com.forcartech.common.core.split.model;

import java.util.List;

/**
 * 拆分中立模型 · 计划草案（L1，<b>不含几何</b>）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description Planner 的只读产出，由 {@code SplitPlanAssembler} 装配为 {@code SplitPlanVO}。
 * <p>M2（2026-09-24）在末尾追加 {@code degraded}/{@code degradeReason}（降级信号），
 * <b>保持向后兼容</b>：旧 5 参构造器仍在（委托到 7 参 canonical，{@code degraded=false}、
 * {@code degradeReason=null}），既有调用点与测试一字不改即可编译。
 * @param groups              分组草案
 * @param conflicts           跨规则冲突
 * @param unmatchedKeywords   一个元件都没匹配到的关键词
 * @param totalNodes          参与分组的元件总数（不计容器盒）
 * @param containerConflicts  被拆散到多个分区的保险丝盒
 * @param degraded            POWER_RAIL 无可用供电轨 / CONTAINER 无容器盒时降级为 connected 语义，置 true
 * @param degradeReason       降级原因（中文短句）；未降级为 null
 */
public record SplitPlan(List<SplitGroupDraft> groups, List<SplitConflict> conflicts,
                        List<String> unmatchedKeywords, int totalNodes,
                        List<SplitContainerConflict> containerConflicts,
                        boolean degraded, String degradeReason) {

    /**
     * 旧 5 参构造器（M2 前的 arity）：委托到 canonical，降级信号取默认值。
     *
     * <p>保留它，是为了让 M1 已落地的既有调用点与测试（如 {@code SplitPlanAssemblerTest:54/144}）
     * <b>一字不改</b>即可编译，保证 157 条测试不变红。
     */
    public SplitPlan(List<SplitGroupDraft> groups, List<SplitConflict> conflicts,
                     List<String> unmatchedKeywords, int totalNodes,
                     List<SplitContainerConflict> containerConflicts) {
        this(groups, conflicts, unmatchedKeywords, totalNodes, containerConflicts, false, null);
    }
}
