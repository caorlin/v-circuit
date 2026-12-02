package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 电器清单明细表（BOM）
 * @author damin
 * @TableName circuit_appliance_list_item
 */
@TableName(value ="circuit_appliance_list_item")
@Data
public class ApplianceListItem implements Serializable {
    /**
     * 清单项ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属模块ID
     */
    private Long applianceListId;

    /**
     * 所属项目ID（冗余加速）
     */
    private Long projectId;

    /**
     * 所属车型ID（冗余加速）
     */
    private Long vehicleModelId;

    /**
     * 图纸编号
     */
    private String drawingNo;

    /**
     * 编号
     */
    private String number;

    /**
     * 元件/部件名称
     */
    private String partName;

    /**
     * 针脚数量
     */
    private String pinCount;

    /**
     * 元件类型：component元件/plugin对插件/Fuse保险盒/ground接地点
     */
    private String type;

    /**
     * 说明
     */
    private String explanation;

    /**
     * 备注
     */
    private String remarks;

    /**
     * 创建者
     */
    private Long creatorId;

    /**
     * 
     */
    private LocalDateTime createTime;

    /**
     * 
     */
    private LocalDateTime updateTime;

    /**
     * 
     */
    @TableLogic
    private Integer isDelete;

    @Serial
    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}