package com.forcartech.model.dto.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/27
 * @description 
 */
@Data
@Schema(description = "更新电器清单请求参数")
public class ApplianceListUpdateRequest implements Serializable {
    @Schema(description = "电器清单id")
    private Long id;

    @Schema(description = "电器清单名称")
    private String applianceListName;

    @Serial
    private static final long serialVersionUID = 1L;
}