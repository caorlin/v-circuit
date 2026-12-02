package com.forcartech.model.entity;

import com.alibaba.excel.annotation.ExcelProperty;
import com.baomidou.mybatisplus.annotation.*;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 电路针脚功能表
 *
 * @author zyj
 * @TableName circuit_pin_function
 */
@TableName(value = "circuit_pin_function")
@Data
public class CircuitPinFunction implements Serializable {
    /**
     * 主键ID（雪花算法生成）
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 项目id
     */
    private Long projectId;

    /**
     * 车型id
     */
    private Long vehicleModelId;

    /**
     *
     */
    private Long diagramId;

    /**
     * 线束名称
     */
    @ExcelProperty(value = "线束名称", index = 0)
    private String harnessName;

    /**
     * 线号
     */
    @ExcelProperty(value = "线号", index = 1)
    private String wireNumber;

    /**
     * 定义/说明
     */
    @ExcelProperty(value = "定义", index = 2)
    private String definition;

    /**
     * 创建人用户ID
     */
    private Long creatorId;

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