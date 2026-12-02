package com.forcartech.model.entity;

import com.alibaba.excel.annotation.ExcelIgnore;
import com.alibaba.excel.annotation.ExcelProperty;
import com.baomidou.mybatisplus.annotation.*;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 对插关系表
 *
 * @author zyj
 * @TableName circuit_docking_plugin
 */
@TableName(value ="circuit_docking_plugin")
@Data
public class CircuitDockingPlugin implements Serializable {
    /**
     * 主键ID（雪花算法生成）
     */
    @TableId(type = IdType.ASSIGN_ID)
    @ExcelIgnore
    private Long id;

    /**
     * 项目ID
     */
    @ExcelIgnore
    private Long projectId;

    /**
     * 车型ID
     */
    @ExcelIgnore
    private Long vehicleModelId;

    /**
     * 电路图ID（关联circuit_diagram.id）
     */
    @ExcelIgnore
    private Long diagramId;

    /**
     * 线束名称A
     */
    @ExcelProperty(value = "线束名称A",index = 0)
    private String harnessNameA;

    /**
     * 插件A
     */
    @ExcelProperty(value = "插件A",index = 1)
    private String connectorA;

    /**
     * 连接符固定为《。
     */
    @ExcelProperty(value = "连接符",index = 2)
    private String connectorSymbol;

    /**
     * 线束名称B
     */
    @ExcelProperty(value = "线束名称B",index = 3)
    private String harnessNameB;

    /**
     * 插件B
     */
    @ExcelProperty(value = "插件B",index = 4)
    private String connectorB;

    /**
     * 创建人用户ID
     */
    @ExcelIgnore
    private Long creatorId;

    /**
     * 创建时间
     */
    @ExcelProperty(value = "创建时间",index = 5)
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @ExcelProperty(value = "更新时间",index = 6)
    private LocalDateTime updateTime;

    /**
     * 逻辑删除：0-未删除，1-已删除
     */
    @TableLogic
    @ExcelIgnore
    private Integer isDelete;

    @Serial
    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}
