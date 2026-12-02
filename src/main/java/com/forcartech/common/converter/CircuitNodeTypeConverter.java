package com.forcartech.common.converter;

import cn.hutool.core.util.StrUtil;
import com.alibaba.excel.converters.Converter;
import com.alibaba.excel.converters.ReadConverterContext;
import com.alibaba.excel.converters.WriteConverterContext;
import com.alibaba.excel.enums.CellDataTypeEnum;
import com.alibaba.excel.metadata.data.WriteCellData;
import com.forcartech.model.enums.CircuitNodeTypeEnum;
import lombok.extern.slf4j.Slf4j;

/**
 * 元件类型 Excel 转换器
 * 导入：Excel 中文描述（如"元件"）转换为 CircuitNodeTypeEnum.type（如"component"）
 * 导出：枚举 type 转换为中文描述
 *
 * @author zyj
 * @date 2026/9/10 17:15
 */
@Slf4j
public class CircuitNodeTypeConverter implements Converter<String> {

    @Override
    public Class<?> supportJavaTypeKey() {
        return String.class;
    }

    @Override
    public CellDataTypeEnum supportExcelTypeKey() {
        return CellDataTypeEnum.STRING;
    }

    /**
     * 导入：中文描述转枚举 type；已是合法 type 时原样返回，未匹配时保留原值
     */
    @Override
    public String convertToJavaData(ReadConverterContext<?> context) {
        String value = context.getReadCellData().getStringValue();
        if (StrUtil.isBlank(value)) {
            return null;
        }
        String trimmedValue = value.trim();
        //中文描述匹配，如"元件" -> "component"
        CircuitNodeTypeEnum nodeTypeEnum = CircuitNodeTypeEnum.getByDesc(trimmedValue);
        if (nodeTypeEnum != null) {
            return nodeTypeEnum.getType();
        }
        //已是合法枚举 type，直接返回，避免重复导入时被改写
        if (CircuitNodeTypeEnum.getByType(trimmedValue) != null) {
            return trimmedValue;
        }
        log.warn("元件类型转换失败,未匹配到枚举,原值保留,value={}", trimmedValue);
        return trimmedValue;
    }

    /**
     * 导出：枚举 type 转中文描述
     */
    @Override
    public WriteCellData<?> convertToExcelData(WriteConverterContext<String> context) {
        String value = context.getValue();
        if (StrUtil.isBlank(value)) {
            return new WriteCellData<>("");
        }
        CircuitNodeTypeEnum nodeTypeEnum = CircuitNodeTypeEnum.getByType(value.trim());
        return new WriteCellData<>(nodeTypeEnum == null ? value : nodeTypeEnum.getDesc());
    }
}
