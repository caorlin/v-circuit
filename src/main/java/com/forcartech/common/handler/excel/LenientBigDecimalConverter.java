package com.forcartech.common.handler.excel;

import com.alibaba.excel.converters.Converter;
import com.alibaba.excel.enums.CellDataTypeEnum;
import com.alibaba.excel.metadata.GlobalConfiguration;
import com.alibaba.excel.metadata.data.ReadCellData;
import com.alibaba.excel.metadata.data.WriteCellData;
import com.alibaba.excel.metadata.property.ExcelContentProperty;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;

/**
 * 数值列的容错转换器
 *
 * @author zyj
 * @date 2026/11/27
 * @description 业务表用「-」表示该格无数据，EasyExcel 自带的 BigDecimalStringConverter
 * 遇到这种值会抛 NumberFormatException 炸掉整表读取。这里把占位符与无法解析的文本
 * 统一转成 null，是否算有效数据交给业务侧判断。
 */
public class LenientBigDecimalConverter implements Converter<BigDecimal> {

    /**
     * 视为「无数据」的占位符（比较前统一转大写）
     */
    private static final Set<String> PLACEHOLDERS = Set.of("-", "—", "–", "/", "\\", "无", "N/A", "NA");

    @Override
    public Class<BigDecimal> supportJavaTypeKey() {
        return BigDecimal.class;
    }

    @Override
    public CellDataTypeEnum supportExcelTypeKey() {
        return CellDataTypeEnum.STRING;
    }

    @Override
    public BigDecimal convertToJavaData(ReadCellData<?> cellData, ExcelContentProperty contentProperty,
                                        GlobalConfiguration globalConfiguration) {
        if (cellData == null || cellData.getType() == null) {
            return null;
        }
        if (cellData.getType() == CellDataTypeEnum.NUMBER) {
            return cellData.getNumberValue();
        }
        String text = cellData.getStringValue();
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.isEmpty() || PLACEHOLDERS.contains(value.toUpperCase(Locale.ROOT))) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            //带单位的脏值（0.5L / 2.5mm²）同样按空处理，一条脏数据不该阻断整表
            return null;
        }
    }

    @Override
    public WriteCellData<?> convertToExcelData(BigDecimal value, ExcelContentProperty contentProperty,
                                               GlobalConfiguration globalConfiguration) {
        if (value == null) {
            return new WriteCellData<>(CellDataTypeEnum.EMPTY);
        }
        return new WriteCellData<>(value);
    }
}
