package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 文件元数据表
 * @author damin
 * @TableName cirucit_file_metadata
 */
@TableName(value ="cirucit_file_metadata")
@Data
public class FileMetadata implements Serializable {
    /**
     * 主键id
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属压缩包文件ID（自关联）
     */
    private Long parentId;

    /**
     * 文件id
     */
    private Long fileId;

    /**
     * 项目id
     */
    private Long projectId;

    /**
     * 车型id
     */
    private Long vehicleModelId;

    /**
     * 原始文件名称(含扩展名)
     */
    private String originalName;

    /**
     * 文件大小
     */
    private Long fileSize;

    /**
     * MIME类型，如 application/zip
     */
    private String mimeType;

    /**
     * 是否为压缩包,0：否，1：是
     */
    private Integer isArchive;

    /**
     * 压缩包内相对路径（仅解压文件有值）
     */
    private String relativePath;

    /**
     * 解析状态：none/parsing/completed/failed
     */
    private String parseStatus;

    /**
     * 对象存储键（唯一标识对象）
     */
    private String storageKey;

    /**
     * 解析结果对象存储键
     */
    private String parseResultStorageKey;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 逻辑删除：0-未删除，1-已删除
     */
    @TableLogic
    private Integer isDelete;

    @Serial
    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}