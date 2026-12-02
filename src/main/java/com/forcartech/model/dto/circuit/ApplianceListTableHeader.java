package com.forcartech.model.dto.circuit;

import com.alibaba.excel.annotation.ExcelProperty;
import com.baomidou.mybatisplus.annotation.TableField;
import com.forcartech.common.converter.CircuitNodeTypeConverter;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/16 14:26
 * @description
 */
@Data
public class ApplianceListTableHeader implements Serializable {
    /**
     * 图纸编号
     */
    @ExcelProperty("图纸编号")
    private String drawingNo;

    /**
     * 编号
     */
    @ExcelProperty("编号")
    private String number;

    /**
     * 元件/部件名称
     */
    @ExcelProperty("名称")
    private String partName;

    /**
     * 针脚数量
     */
    @ExcelProperty("针脚")
    private String pinCount;

    /**
     * 元件类型（Excel 为中文描述，导入时转换为 CircuitNodeTypeEnum.type）
     */
    @ExcelProperty(value = "类型", converter = CircuitNodeTypeConverter.class)
    private String type;

    /**
     * 说明
     */
    @ExcelProperty("说明")
    private String explanation;

    /**
     * 备注
     */
    @ExcelProperty("备注")
    private String remarks;

    @Serial
    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}
