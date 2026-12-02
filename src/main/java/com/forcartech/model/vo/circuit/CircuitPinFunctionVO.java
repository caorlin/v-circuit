package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * @author zyj
 * @date 2026/9/4 11:07
 * @description
 */
@Data
@Schema(description = "针脚功能视图")
public class CircuitPinFunctionVO implements Serializable {
    /**
     * 主键ID（雪花算法生成）
     */
    @Schema(description = "主键ID")
    private Long id;

    /**
     *
     */
    @Schema(description = "电路图名称")
    private String diagramName;

    /**
     * 线束名称
     */
    @Schema(description = "线束名称")
    private String harnessName;

    /**
     * 线号
     */
    @Schema(description = "线号")
    private String wireNumber;

    /**
     * 定义/说明
     */
    @Schema(description = "定义/说明")
    private String definition;

    /**
     * 创建人用户ID
     */
    @Schema(description = "创建人用户")
    private String creatorName;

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
