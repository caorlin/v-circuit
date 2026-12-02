package com.forcartech.common.core.split.model;

import com.forcartech.common.core.split.gate.GateReport;
import com.forcartech.model.vo.circuit.ProvenanceVO;

import java.util.List;

/**
 * AI 计划编排结果（服务 §3.1、§5.3、S6/S8）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 由 {@code AiPlanPlanner.plan} 产出，L3 据此决定 {@code groups}/{@code shadowPlan} 与 audit。
 * <p>⚠ 相对架构 §3.1 的 5 字段，本实现<b>追加</b> {@code degraded}/{@code degradeReason}/{@code rawPlanJson}/
 * {@code resolvedPlanJson}：§5.3 编排伪代码要求 {@code r.degraded()}，audit（S7）要求原始/展开计划 JSON。
 * 二者是同一记录的必要组成，已在回传中说明该扩展。
 *
 * @param plan            种子展开后的生效计划（降级/不可用时为 null）
 * @param provenance      溯源（{planner,model,digestHash,params,lastGateReport}）
 * @param unmatchedSeeds  空分区种子（{@code kw:}/{@code no:}/{@code unit:} 前缀，保序）
 * @param explanation     AI 组级理由 + 全局说明
 * @param lastGateReport  最后一次闸门报告（通过时 valid=true、violations=[]）
 * @param degraded        是否降级（模型不可用/超时/超轮次/闸门最终未过）
 * @param degradeReason   降级原因（中文短句）；未降级 null
 * @param rawPlanJson     AI 原始计划 JSON（audit 用）
 * @param resolvedPlanJson 种子展开后的计划 JSON（audit / apply 输入）
 */
public record AiPlanResult(SplitPlan plan, ProvenanceVO provenance, List<String> unmatchedSeeds,
                           List<String> explanation, GateReport lastGateReport,
                           boolean degraded, String degradeReason,
                           String rawPlanJson, String resolvedPlanJson) {

    /**
     * 紧凑构造器：列表字段兜底不可变，闸门报告兜底为空报告。
     */
    public AiPlanResult {
        unmatchedSeeds = unmatchedSeeds == null ? List.of() : List.copyOf(unmatchedSeeds);
        explanation = explanation == null ? List.of() : List.copyOf(explanation);
        lastGateReport = lastGateReport == null ? GateReport.fail(List.of()) : lastGateReport;
    }

    /**
     * 构造降级结果（无计划、{@code degraded=true}）。
     *
     * @param reason     降级原因（中文短句）
     * @param report     最后一次闸门报告（可为 null → 空失败报告）
     * @param provenance 溯源（可为 null）
     * @param rawPlanJson 原始计划 JSON（可为 null）
     * @return 降级结果
     */
    public static AiPlanResult degraded(String reason, GateReport report, ProvenanceVO provenance,
                                        String rawPlanJson) {
        return new AiPlanResult(null, provenance, List.of(), List.of(), report, true, reason, rawPlanJson, null);
    }
}
