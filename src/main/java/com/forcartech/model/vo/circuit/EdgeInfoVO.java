package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/22 11:44
 * @description
 */
@Data
@NoArgsConstructor
@Schema(description = "导线信息")
public class EdgeInfoVO implements Serializable {
    /**
     * 线号
     */
    @Schema(description = "线号")
    private String lineNumber;

    /**
     * 截面积
     */
    @Schema(description = "截面积")
    private String area;

    /**
     * 颜色
     */
    @Schema(description = "颜色")
    private String color;

    /**
     * 导线标准
     */
    @Schema(description = "导线标准")
    private String wireStandards;

    /**
     * 长度
     */
    @Schema(description = "长度")
    private String length;

    @Serial
    private static final long serialVersionUID = 1L;
}
