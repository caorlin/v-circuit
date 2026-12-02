package com.forcartech.model.vo.project;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * @author damin
 * @date 2026/7/28
 * @description 项目信息VO
 **/
@Data
@Schema(description = "项目信息VO")
public class ProjectVO implements Serializable {
    @Schema(description = "主键id")
    private Long id;

    @Schema(description = "项目名称")
    private String name;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "创建者")
    private String creator;

    @Schema(description = "状态：active-启用，inactive-停用")
    private String status;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
