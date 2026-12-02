package com.forcartech.model.dto.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * @author zyj
 * @date 2026/10/10 16:07
 * @description
 */
@Data
@Schema(description = "线束新增请求")
public class CircuitWiresInsertRequest implements Serializable {
    /**
     * 线号（网络标识）
     */
    @Schema(description = "线号")
    private String wireNo;

    /**
     * From节点名
     */
    @Schema(description = "From节点名")
    private String fromNode;

    /**
     * From孔位
     */
    @Schema(description = "From孔位")
    private String fromPin;

    /**
     * To节点名
     */
    @Schema(description = "To节点名")
    private String toNode;

    /**
     * To孔位
     */
    @Schema(description = "To孔位")
    private String toPin;

    /**
     * 线径
     */
    @Schema(description = "线径")
    private BigDecimal wireDiameter;

    /**
     * 线色
     */
    @Schema(description = "线色")
    private String wireColor;

    /**
     * 线规
     */
    @Schema(description = "线规")
    private String wireGauge;

    /**
     * 线长
     */
    @Schema(description = "线长")
    private BigDecimal wireLength;

    /**
     * 模块代码
     */
    @Schema(description = "模块代码")
    private String moduleCode;

    /**
     * 线束名称
     */
    @Schema(description = "线束名称")
    private String harnessName;

    /**
     * 针脚定义
     */
    @Schema(description = "针脚定义")
    private String definition;

    @Serial
    private static final long serialVersionUID = 1L;
}
