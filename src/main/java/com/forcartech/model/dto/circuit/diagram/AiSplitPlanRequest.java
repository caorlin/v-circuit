package com.forcartech.model.dto.circuit.diagram;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 拆分计划请求（{@code /split/plan/{diagramId}/ai}，服务 §5.1）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 与 {@code SplitPlanRequest} 区别：本 DTO 只服务 AI 计划端点，
 * {@code intent} 为自然语言诉求（原样透传模型）；{@code strategy}/{@code semanticStrategy}
 * 是<b>确定性基线/回退策略</b>（影子对照 + AI 失败降级用），不是 AI 策略。
 */
@Data
@Schema(description = "AI 拆分计划请求")
public class AiSplitPlanRequest implements Serializable {

    /**
     * 自然语言诉求（如「按保险丝盒拆，每盒一张图」）；空则不注入
     */
    @Schema(description = "自然语言诉求（空则不注入）")
    private String intent;

    /**
     * 确定性基线/回退策略（KEYWORD/SEMANTIC/POWER_RAIL/CONTAINER），默认 SEMANTIC；未知 → 40000
     */
    @Schema(description = "确定性基线/回退策略，默认 SEMANTIC")
    private String strategy;

    /**
     * 属性聚类策略（仅 strategy=SEMANTIC 生效），默认 auto
     */
    @Schema(description = "属性聚类策略（仅 SEMANTIC 生效），默认 auto")
    private String semanticStrategy;

    @Serial
    private static final long serialVersionUID = 1L;
}
