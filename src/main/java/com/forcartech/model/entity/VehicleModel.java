package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 车型表（含品牌、车系、创建人）
 * @TableName vehicle_model
 */
@TableName(value ="vehicle_model")
@Data
public class VehicleModel implements Serializable {
    /**
     * 车型ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属项目ID
     */
    private Long projectId;

    /**
     * vin
     */
    private String vin;

    /**
     * 品牌名称
     */
    private String brandName;

    /**
     * 车系名称
     */
    private String seriesName;

    /**
     * 车型名称
     */
    private String modelName;

    /**
     * 年款
     */
    private Integer year;

    /**
     * 创建人用户ID
     */
    private Long creatorId;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 逻辑删除
     */
    @TableLogic
    private Integer isDelete;

    @Serial
    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}