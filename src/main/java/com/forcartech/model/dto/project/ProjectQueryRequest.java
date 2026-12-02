package com.forcartech.model.dto.project;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author damin
 * @date 2026/7/28
 * @description 项目查询请求
 **/
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "项目查询请求")
public class ProjectQueryRequest extends PageRequest implements Serializable {
    @Schema(description = "项目名称")
    private String name;

    @Schema(description = "状态：active-启用，inactive-停用")
    private String status;

    @Serial
    private static final long serialVersionUID = 1L;
}
