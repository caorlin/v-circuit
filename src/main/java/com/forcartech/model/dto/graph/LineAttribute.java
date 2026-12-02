package com.forcartech.model.dto.graph;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * @author zyj
 * @date 2026/7/15 14:38
 * @description
 */
@Data
@Builder
@Schema(description = "导线信息")
public class LineAttribute implements Serializable {
    /**
     * 截面积
     */
    @Schema(description = "截面积")
    private BigDecimal area;

    /**
     * 颜色
     */
    @Schema(description = "颜色")
    private String color;

    @Schema(description = "导线定义")
    private String definition;


    @Serial
    private static final long serialVersionUID = 1L;
}
