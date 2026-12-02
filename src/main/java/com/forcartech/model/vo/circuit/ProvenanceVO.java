package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;

/**
 * AI 计划溯源信息（{@code provenance}，服务 §5.2、S6）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description <b>确定性策略（KEYWORD/SEMANTIC/POWER_RAIL/CONTAINER）恒 {@code null}</b>，
 * 只有 AI 计划（{@code /ai} 端点）才填全。{@code model} 只放模型<b>标识</b>（如 {@code deepseek-chat}），
 * <b>绝不返回 api-key</b>（§10.4 密钥红线）。
 */
@Data
@Schema(description = "AI 计划溯源信息")
public class ProvenanceVO implements Serializable {

    /**
     * 计划器标识：AI 计划恒 {@code "ai"}；确定性策略恒 {@code null}
     */
    @Schema(description = "计划器标识（ai）")
    private String planner;

    /**
     * 模型标识（如 deepseek-chat）；不含密钥
     */
    @Schema(description = "模型标识（不含密钥）")
    private String model;

    /**
     * 语义摘要 SHA-256（复现用）
     */
    @Schema(description = "语义摘要 SHA-256（复现用）")
    private String digestHash;

    /**
     * 工程预算快照（可审计）：至少含 digestMaxNodes / digestMaxNodesSource / sampleComponents /
     * sampleWires / sampleUnits / blockSize / maxRounds / timeoutMs / unitIdScheme
     */
    @Schema(description = "工程预算快照（可审计）")
    private Map<String, Object> params;

    /**
     * 最后一次闸门报告（通过时 valid=true、violations=[]）
     */
    @Schema(description = "最后一次闸门报告")
    private GateReportVO lastGateReport;

    @Serial
    private static final long serialVersionUID = 1L;
}
