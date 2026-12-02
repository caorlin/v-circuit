package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 对插关系表
 *
 * @author zyj
 * @TableName circuit_docking_plugin
 */
@Data
@Schema(description = "对插关系表视图")
public class CircuitDockingPluginVO implements Serializable {
    /**
     * 主键ID（雪花算法生成）
     */
    @Schema(description = "主键ID")
    private Long id;

    /**
     * 电路图ID（关联circuit_diagram.id）
     */
    @Schema(description = "电路图ID")
    private String diagramName;

    /**
     * 线束名称A
     */
    @Schema(description = "线束名称A")
    private String harnessNameA;

    /**
     * 插件A
     */
    @Schema(description = "插件A")
    private String connectorA;

    /**
     * 连接符（如：-、/、对接等）
     */
    @Schema(description = "连接符,固定为《")
    private String connectorSymbol;

    /**
     * 线束名称B
     */
    @Schema(description = "线束名称B")
    private String harnessNameB;

    /**
     * 插件B
     */
    @Schema(description = "插件B")
    private String connectorB;

    /**
     * 创建人用户ID
     */
    @Schema(description = "创建人用户ID")
    private String creator;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}