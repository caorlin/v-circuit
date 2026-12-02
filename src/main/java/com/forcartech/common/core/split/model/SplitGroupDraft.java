package com.forcartech.common.core.split.model;

import java.util.List;

/**
 * 拆分中立模型 · 单组草案（L1，<b>不含任何坐标/几何字段</b>）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description Planner 只产出「分几组、每组装什么 id」；几何计算一律交给
 * {@code CircuitGraphCutter}（L2）。{@code nodeIds}/{@code edgeIds} 是本层唯一与拓扑相关的信息。
 * <p>M2（2026-09-24）在末尾追加 {@code supplyLabels}（只读供电轨标签清单），<b>保持向后兼容</b>：
 * 旧 10 参构造器仍在（委托到 11 参 canonical，{@code supplyLabels=List.of()}），
 * 既有调用点与测试一字不改即可编译。
 * @param key             分组标识（{@code rule:<下标>} / {@code keyword:residual} / {@code harness:<id>} /
 *                        {@code rail:<前缀>} / {@code container:<盒id>} …）
 * @param name            默认分组名
 * @param basis           分组依据文案
 * @param nodeIds         成员元件 id
 * @param edgeIds         成员导线 id（含跨区线）
 * @param seedLabels      关键词直接命中的元件（≤3）
 * @param throughLabels   沿途带出的元件（≤2）
 * @param stopAtLabels    追到的边界（≤3，形如「电源框 BAT1」，不含插件端子）；
 *                        POWER_RAIL 下承载「供应来源串」（如「电源节点 BAT1#R2(IG1)」）
 * @param openEnded       既没追到电源也没追到搭铁
 * @param matchedKeywords 该规则里真正命中到元件的关键词
 * @param supplyLabels    本组的供电轨标签清单（POWER_RAIL = 该轨组 labels，如 {@code ["IG1","IG2"]}；
 *                        CONTAINER = 组内供电域标签；其它策略/降级 = {@code []}，只读）
 */
public record SplitGroupDraft(String key, String name, String basis,
                              List<String> nodeIds, List<String> edgeIds,
                              List<String> seedLabels, List<String> throughLabels, List<String> stopAtLabels,
                              boolean openEnded, List<String> matchedKeywords,
                              List<String> supplyLabels) {

    /**
     * 旧 10 参构造器（M2 前的 arity）：委托到 canonical，{@code supplyLabels} 取空列表。
     *
     * <p>保留它，是为了让 M1 已落地的既有调用点（如 {@code SemanticClusterPlanner}、
     * {@code SplitPlanAssemblerTest}）<b>一字不改</b>即可编译，保证 157 条测试不变红。
     */
    public SplitGroupDraft(String key, String name, String basis,
                           List<String> nodeIds, List<String> edgeIds,
                           List<String> seedLabels, List<String> throughLabels, List<String> stopAtLabels,
                           boolean openEnded, List<String> matchedKeywords) {
        this(key, name, basis, nodeIds, edgeIds, seedLabels, throughLabels, stopAtLabels,
                openEnded, matchedKeywords, List.of());
    }
}
