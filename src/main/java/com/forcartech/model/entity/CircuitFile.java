package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 文件表
 *
 * @author damin
 * @TableName circuit_file
 */
@TableName(value = "circuit_file")
@Data
public class CircuitFile implements Serializable {
    /**
     * 主键id
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 上传用户id
     */
    private Long userId;

    /**
     * 项目id
     */
    private Long projectId;

    /**
     * 绑定的车型id
     */
    private Long vehicleModelId;

    /**
     * 文件名称
     */
    private String fileName;

    /**
     * 文件类型: PDF/压缩包
     */
    private String fileType;

    /**
     * 文件状态：pending/uploading/extracting/completed/failed
     */
    private String status;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 逻辑删除；0：未删除，1：删除
     */
    @TableLogic
    private Integer isDelete;

    @Serial
    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}