package com.forcartech.model.dto.project;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author damin
 * @date 2026/7/28
 * @description 项目添加请求
 **/
@Data
@Schema(description = "项目添加请求")
public class ProjectAddRequest implements Serializable {
    @Schema(description = "项目名称", example = "新项目")
    private String name;

    @Schema(description = "描述", example = "项目描述")
    private String description;

    @Schema(description = "状态：active-启用，inactive-停用", example = "active")
    private String status;

    @Serial
    private static final long serialVersionUID = 1L;
}
