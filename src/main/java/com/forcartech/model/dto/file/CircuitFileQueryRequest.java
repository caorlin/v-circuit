package com.forcartech.model.dto.file;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/3 16:48
 * @description 文件列表查询请求参数
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "文件列表查询请求参数")
public class CircuitFileQueryRequest extends PageRequest implements Serializable {

    /**
     * 文件名称（模糊查询）
     */
    @Schema(description = "文件名称")
    private String fileName;

    /**
     * 用户名称（模糊查询）
     */
    @Schema(description = "用户名称")
    private String userName;

    /**
     * 文件状态：pending/uploading/extracting/completed/failed
     */
    @Schema(description = "文件状态")
    private String fileStatus;

    /**
     * 解析状态：none/parsing/completed/failed
     */
    @Schema(description = "解析状态：none/parsing/completed/failed，上传的是PDF文件时才有该字段", examples = {"none", "parsing", "completed", "failed"})
    private String parseStatus;

    @Schema(description = "项目id")
    private Long projectId;

    @Schema(description = "车型id")
    private Long vehicleModelId;

    @Serial
    private static final long serialVersionUID = 1L;
}
