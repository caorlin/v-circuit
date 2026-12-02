package com.forcartech.service.circuit.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forcartech.common.config.CircuitSplitProperties;
import com.forcartech.common.core.split.model.AiPlanResult;
import com.forcartech.mapper.circuit.CircuitSplitPlanAuditMapper;
import com.forcartech.model.entity.CircuitSplitPlanAudit;
import com.forcartech.model.vo.circuit.ProvenanceVO;
import com.forcartech.service.circuit.CircuitSplitPlanAuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 电路图拆分计划审计写服务实现（服务 §3.1、§6.2、S7）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 组装字段口径：{@code strategy} 恒 {@code ai}（本端点专用审计）；
 * {@code digestHash/model} 取自 {@code provenance}（<b>不含密钥</b>）；
 * {@code gateReport} 序列化最后一次闸门报告；{@code degraded} 与编排结果一致。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CircuitSplitPlanAuditServiceImpl
        extends ServiceImpl<CircuitSplitPlanAuditMapper, CircuitSplitPlanAudit>
        implements CircuitSplitPlanAuditService {

    private final ObjectMapper objectMapper;

    @Override
    public boolean saveAudit(CircuitSplitPlanAudit audit) {
        if (audit == null) {
            return false;
        }
        if (audit.getCreateTime() == null) {
            audit.setCreateTime(LocalDateTime.now());
        }
        return save(audit);
    }

    @Override
    public Long record(AiPlanResult result, Long projectId, Long sourceDiagramId, Long operatorId) {
        CircuitSplitPlanAudit audit = new CircuitSplitPlanAudit();
        audit.setProjectId(projectId);
        audit.setSourceDiagramId(sourceDiagramId);
        // 本审计表只服务 AI 计划层，策略恒 ai（DDL 注释：planner：ai / deterministic）
        audit.setStrategy(CircuitSplitProperties.PLANNER_AI);
        ProvenanceVO provenance = result == null ? null : result.provenance();
        audit.setDigestHash(provenance == null ? null : provenance.getDigestHash());
        audit.setModel(provenance == null ? null : provenance.getModel());
        audit.setPlanJson(result == null ? null : result.rawPlanJson());
        audit.setResolvedJson(result == null ? null : result.resolvedPlanJson());
        audit.setGateReport(result == null ? null : toJson(result.lastGateReport()));
        audit.setDegraded(result != null && result.degraded());
        audit.setCreatedBy(operatorId);
        boolean saved = saveAudit(audit);
        if (!saved) {
            log.error("AI 计划审计落库失败,projectId={},sourceDiagramId={}", projectId, sourceDiagramId);
            return null;
        }
        return audit.getId();
    }

    /**
     * 闸门报告 → JSON（失败只 warn 不阻断，审计可缺该字段）。
     */
    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("闸门报告序列化失败，审计该字段置空：{}", e.getMessage());
            return null;
        }
    }
}
