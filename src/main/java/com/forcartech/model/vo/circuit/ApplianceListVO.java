package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/27 11:49
 * @description
 */
@Data
@Schema(description = "电器清单模块详情")
public class ApplianceListVO implements Serializable {
    @Schema(description = "电器清单id")
    private Long id;

    @Schema(description = "电器清单模块名称")
    private String moduleName;

    @Serial
    private static final long serialVersionUID = 1L;
}
