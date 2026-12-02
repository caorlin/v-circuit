package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 闸门报告契约（{@code provenance.lastGateReport}，服务 §5.2、S8）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 与 {@code com.forcartech.model.dto.graph.x6.ValidationReport} <b>同形</b>
 * （{@code valid + errors[]}），字段名对前端统一为 {@code violations}。
 * {@code rule} 直接用闸门号 G1=1 … G6=6。
 */
@Data
@Schema(description = "拆分计划闸门报告")
public class GateReportVO implements Serializable {

    /**
     * 是否通过（G1–G6 全部满足）
     */
    @Schema(description = "是否通过")
    private Boolean valid;

    /**
     * 违规项数（= violations.size()，自审「严格递减」的依据）
     */
    @Schema(description = "违规项数")
    private Integer violationCount;

    /**
     * 违规清单
     */
    @Schema(description = "违规清单")
    private List<ViolationVO> violations;

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 单条违规项（{@code rule/path/msg/expected}，与 {@code ValidationError} 同形）。
     *
     * @author zyj
     * @date 2026/9/24
     */
    @Data
    @Schema(description = "闸门违规项")
    public static class ViolationVO implements Serializable {

        /**
         * 规则号（G1=1 … G6=6）
         */
        @Schema(description = "规则号（G1=1 … G6=6）")
        private Integer rule;

        /**
         * 定位路径（如 {@code $.parts[2]} / {@code $.units[5]} / {@code $.ids}）
         */
        @Schema(description = "定位路径")
        private String path;

        /**
         * 中文说明（可直接回喂模型）
         */
        @Schema(description = "中文说明")
        private String msg;

        /**
         * 期望值
         */
        @Schema(description = "期望值")
        private String expected;

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
