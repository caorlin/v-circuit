package com.forcartech.model.dto.circuit;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/28 14:11
 * @description
 */
@Data
public class CircuitTableHeaderDTO implements Serializable {
    @ExcelProperty("线号")
    private String wireNo;

    @ExcelProperty("截面积")
    private String wireDiameter;

    @ExcelProperty("颜色")
    private String wireColor;

    @ExcelProperty("导线标准")
    private String wireGauge;

    @ExcelProperty("长度")
    private String wireLength;

    @ExcelProperty("From")
    private String fromNode;

    @ExcelProperty("左孔位")
    private String fromPin;

    @ExcelProperty("To")
    private String toNode;

    @ExcelProperty("右孔位")
    private String toPin;

    @ExcelProperty("模块代码")
    private String moduleCode;

    @Serial
    private static final long serialVersionUID = 1L;
}
