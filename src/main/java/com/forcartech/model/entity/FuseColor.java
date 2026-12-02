package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serializable;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 项目熔丝色覆盖表（一行 = 一个熔丝类型的色值）
 *
 * @author zyj
 * @TableName circuit_standard_fuse_color
 */
@TableName(value = "circuit_standard_fuse_color")
@Data
public class FuseColor implements Serializable {
    /**
     * 主键
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属项目ID（软关联 project.id）
     */
    private Long projectId;

    /**
     * 熔丝类型键：fuse_5a/fuse_7_5a/fuse_10a/fuse_15a/fuse_20a/fuse_25a/fuse_30a/fuse_40a/fuse_large
     */
    private String fuseKey;

    /**
     * CSS 色值，如 #CC0000
     */
    private String color;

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
    private Integer isDelete;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}