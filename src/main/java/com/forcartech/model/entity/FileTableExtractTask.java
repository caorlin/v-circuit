package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 文件解析任务表
 * @author zyj
 * @TableName cirucit_file_table_extractor_task
 */
@TableName(value ="cirucit_file_table_extractor_task")
@Data
public class FileTableExtractTask implements Serializable {
    /**
     * 主键ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 关联的file_metadata表ID
     */
    private Long fileMetadataId;

    /**
     * 文件所属用户ID（冗余加速查询）
     */
    private Long userId;

    /**
     * 项目id
     */
    private Long projectId;

    /**
     * 车型id
     */
    private Long vehicleModelId;

    /**
     * 解析类型：excel/csv/pdf/custom
     */
    private String parseType;

    /**
     * 状态：pending/parsing/completed/failed/cancelled
     */
    private String status;

    /**
     * 进度百分比 0-100
     */
    private Integer progress;

    /**
     * 解析出的总行数（表格类有效）
     */
    private Integer totalRows;

    /**
     * 解析开始时间
     */
    private LocalDateTime parseStartTime;

    /**
     * 解析结束时间
     */
    private LocalDateTime parseEndTime;

    /**
     * 失败时的错误信息
     */
    private String errorMessage;

    /**
     * 解析结果存储键（MinIO）
     */
    private String resultStorageKey;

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