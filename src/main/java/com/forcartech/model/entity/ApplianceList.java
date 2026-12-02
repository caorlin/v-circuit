package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 电器模块定义表
 *
 * @author zyj
 * @TableName circuit_appliance_list
 */
@TableName(value = "circuit_appliance_list")
@Data
public class ApplianceList implements Serializable {
    /**
     * 清单ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属项目ID
     */
    private Long projectId;

    /**
     * 所属车型ID
     */
    private Long vehicleModelId;

    /**
     * 模块名称（如电源模块、控制模块）
     */
    private String applianceListName;

    /**
     * 描述
     */
    private String description;

    /**
     * 创建者
     */
    private Long creatorId;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 关系日期
     */
    private LocalDateTime updateTime;

    /**
     * 逻辑删除
     */
    @TableLogic
    private Integer isDelete;

    @Serial
    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}