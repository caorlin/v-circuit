package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * @author zyj
 * @date 2026/8/3 15:44
 * @description
 */
@Data
@Schema(description = "连接关系表格信息")
public class CircuitWiresVO implements Serializable {
    /**
     * 主键
     */
    @Schema(description = "主键")
    private Long id;

    /**
     * 项目名称
     */
    @Schema(description = "项目名称")
    private String projectName;

    /**
     * 车型
     */
    @Schema(description = "车型名称")
    private String vehicleModelName;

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

    @Schema(description = "创建人")
    private String creator;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
