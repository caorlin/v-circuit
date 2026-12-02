package com.forcartech.model.entity;

import com.alibaba.excel.annotation.ExcelIgnore;
import com.alibaba.excel.annotation.ExcelProperty;
import com.baomidou.mybatisplus.annotation.*;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 线缆连接表
 * @author zyj
 * @TableName circuit_wires
 */
@TableName(value ="circuit_wires")
@Data
public class CircuitWires implements Serializable {
    /**
     * 主键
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
     * 电路图id
     */
    @ExcelIgnore
    private Long diagramId;

    /**
     * 线号（网络标识）
     */
    @ExcelProperty(value = "线号", index = 1)
    private String wireNo;

    /**
     * From节点名
     */
    @ExcelProperty(value = "From", index = 2)
    private String fromNode;

    /**
     * From孔位
     */
    @ExcelProperty(value = "孔位1(From)", index = 3)
    private String fromPin;

    /**
     * To节点名
     */
    @ExcelProperty(value = "To", index = 4)
    private String toNode;

    /**
     * To孔位
     */
    @ExcelProperty(value = "孔位2(To)", index = 5)
    private String toPin;

    /**
     * 线径
     */
    @ExcelProperty(value = "线径", index = 6)
    private BigDecimal wireDiameter;

    /**
     * 线色
     */
    @ExcelProperty(value = "线色", index = 7)
    private String wireColor;

    /**
     * 线色归一化编码（导入时解析得出，如 y/l、#CC0000）
     * 仅作落库/出图辅助字段，不来自 Excel，必须忽略表头，否则会破坏列序或读出不存在的列
     */
    @ExcelIgnore
    @TableField("wire_color_code")
    private String wireColorCode;

    /**
     * 线色识别状态：1-已映射 2-未识别 3-空（见 WireColorStatus）
     */
    @ExcelIgnore
    @TableField("wire_color_status")
    private Integer wireColorStatus;

    /**
     * 线规
     */
    @ExcelProperty(value = "导线标准", index = 8)
    private String wireGauge;

    /**
     * 线长
     */
    @ExcelIgnore
    private BigDecimal wireLength;

    /**
     * 模块代码
     */
    @ExcelProperty(value = "模块代码", index = 9)
    private String moduleCode;

    /**
     * 创建人id
     */
    @ExcelIgnore
    private Long creatorId;

    /**
     * 创建时间
     */
    @ExcelIgnore
    private LocalDateTime createTime;

    /**
     * 
     */
    @ExcelIgnore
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