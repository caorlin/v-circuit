package com.forcartech.service.circuit;

import com.baomidou.mybatisplus.extension.service.IService;
import com.forcartech.common.core.split.model.AiPlanResult;
import com.forcartech.model.entity.CircuitSplitPlanAudit;

/**
 * 电路图拆分计划审计写服务（服务 §3.1、S7）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description <b>只写审计</b>：{@code /ai} 无论成败都落一条，供复现/追溯；不参与 {@code apply}。
 */
public interface CircuitSplitPlanAuditService extends IService<CircuitSplitPlanAudit> {

    /**
     * 原始保存（唯一落库入口，便于桩验）。
     *
     * @param audit 审计实体
     * @return 是否成功
     */
    boolean saveAudit(CircuitSplitPlanAudit audit);

    /**
     * 由 AI 计划编排结果组装并落一条审计。
     *
     * @param result          AI 计划结果（含 provenance/gateReport/degraded/原始与展开 JSON）
     * @param projectId       项目ID
     * @param sourceDiagramId 源电路图ID
     * @param operatorId      操作人ID（可为 null）
     * @return 审计记录 id（保存失败返回 null）
     */
    Long record(AiPlanResult result, Long projectId, Long sourceDiagramId, Long operatorId);
}
