package com.forcartech.model.dto.project;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author damin
 * @date 2026/7/28
 * @description 项目更新请求
 **/
@Data
@Schema(description = "项目更新请求")
public class ProjectUpdateRequest implements Serializable {
    @Schema(description = "项目id", example = "1")
    private Long id;

    @Schema(description = "项目名称", example = "更新后的项目名")
    private String name;

    @Schema(description = "描述", example = "更新后的描述")
    private String description;

    @Schema(description = "状态：active-启用，inactive-停用", example = "active")
    private String status;

    @Serial
    private static final long serialVersionUID = 1L;
}
