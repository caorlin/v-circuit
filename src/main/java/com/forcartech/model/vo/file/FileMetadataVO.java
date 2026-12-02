package com.forcartech.model.vo.file;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * @author zyj
 * @date 2026/7/6 16:02
 * @description
 **/
@Data
@Schema(description = "文件详情")
public class FileMetadataVO implements Serializable {
    /**
     * 主键id
     */
    @Schema(description = "文件元数据id")
    private Long id;

    /**
     * 文件id
     */
    @Schema(description = "文件id")
    private Long fileId;

    /**
     * 来源
     */
    @Schema(description = "文件来源")
    private String sourceFile;

    /**
     * 原始文件名称(含扩展名)
     */
    @Schema(description = "原始文件名称")
    private String originalName;

    /**
     * 解析状态：none/parsing/completed/failed
     */
    @Schema(description = "解析状态：none/parsing/completed/failed")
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
