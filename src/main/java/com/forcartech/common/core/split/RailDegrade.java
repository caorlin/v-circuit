package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitPlan;
import com.forcartech.model.dto.circuit.diagram.SplitPlanRequest;
import lombok.extern.slf4j.Slf4j;

/**
 * L1 共用降级（R4）：{@code POWER_RAIL} 无可用供电轨 / {@code CONTAINER} 无容器盒时，
 * 按 {@code connected} 语义分组。
 *
 * @author zyj
 * @date 2026/9/24
 * @description <b>两个 Planner 都调它，绝不各写一份</b>。降级完全复用
 * {@link SemanticClusterPlanner} 的 {@code connected} 语义（一单元一图 / 孤立点 / 独立导线 / 兜底分量），
 * 只是把 {@code degraded} 置 true 并落到 {@code degradeReason}。
 * <ul>
 *   <li>{@code basis} 一律 {@code SplitBasisEnum.CONNECTED.getText()} = 「线路连接关系」；</li>
 *   <li>每个组 {@code supplyLabels} = 空（无轨）；</li>
 *   <li><b>不报空计划、不抛错</b>；降级信号由 {@code SplitPlan.degraded}/{@code degradeReason} 承载。</li>
 * </ul>
 * 本层<b>只产出分组，零 DB</b>（只吃中立模型）。
 */
@Slf4j
public final class RailDegrade {

    private RailDegrade() {
    }

    /**
     * 按 {@code connected} 语义分组并打上降级信号。
     *
     * @param graph      中立图
     * @param totalNodes 参与分组的元件总数（不计容器盒）
     * @param reason     降级原因（中文短句）
     * @return 降级后的 {@code SplitPlan}（{@code degraded=true}、{@code degradeReason=reason}）
     */
    public static SplitPlan toConnected(SplitGraph graph, int totalNodes, String reason) {
        SplitPlanRequest request = new SplitPlanRequest();
        request.setStrategy("SEMANTIC");
        request.setSemanticStrategy("connected");
        SplitPlan base = new SemanticClusterPlanner().plan(graph, request);
        log.info("按线路连接关系降级分组,原因={},分组数={},总元件数={}", reason, base.groups().size(), totalNodes);
        return new SplitPlan(base.groups(), base.conflicts(), base.unmatchedKeywords(),
                totalNodes, base.containerConflicts(), true, reason);
    }
}
