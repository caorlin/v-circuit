package com.forcartech.model.vo.file;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * @author zyj
 * @date 2026/7/3 16:36
 * @description 文件视图
 **/
@Data
@Schema(description = "文件视图")
public class CircuitFileVO implements Serializable {
    /**
     * 主键id
     */
    @Schema(description = "主键id")
    private Long id;

    @Schema(description = "文件元数据id")
    private Long fileMetadataId;

    /**
     * 上传用户id
     */
    @Schema(description = "上传用户id")
    private String username;

    @Schema(description = "文件名称")
    private String filename;

    /**
     * 绑定的车型id
     */
    @Schema(description = "绑定的车型id")
    private Long vehicleModelId;

    /**
     * 文件类型: PDF/压缩包
     */
    @Schema(description = "文件类型: PDF/压缩包")
    private String fileType;

    /**
     * pending/uploading/extracting/completed/failed
     */
    @Schema(description = "文件状态：pending/uploading/extracting/completed/failed")
    private String status;

    /**
     * 解析状态：none/parsing/completed/failed
     */
    @Schema(description = "解析状态：none/parsing/completed/failed，上传的是PDF文件时才有该字段", examples = {"none", "parsing", "completed", "failed"})
    private String parseStatus;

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
