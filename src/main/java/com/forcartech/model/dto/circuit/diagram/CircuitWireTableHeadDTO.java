package com.forcartech.model.dto.circuit.diagram;

import com.alibaba.excel.annotation.ExcelIgnore;
import com.alibaba.excel.annotation.ExcelProperty;
import com.forcartech.common.handler.excel.LenientBigDecimalConverter;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;

/**
 * @author zyj
 * @date 2026/10/10 13:58
 * @description
 */
@Data
public class CircuitWireTableHeadDTO implements Serializable {

    /**
     * 业务表用这些符号表示「该格无数据」
     */
    private static final Set<String> PLACEHOLDERS = Set.of("-", "—", "–", "/", "\\", "无", "N/A", "NA");

    @ExcelProperty(value = "序号",index = 0)
    private Integer number;

    @ExcelProperty(value = "线号",index = 1)
    private String wireNo;

    @ExcelProperty(value = "线束名称",index = 2)
    private String wireName;

    @ExcelProperty(value = "From",index = 3)
    private String fromNode;

    @ExcelProperty(value = "孔位1(From)",index = 4)
    private String fromPin;

    @ExcelProperty(value = "To",index = 5)
    private String toNode;

    @ExcelProperty(value = "孔位2(To)",index = 6)
    private String toPin;

    /**
     * 线径：业务表允许填「-」表示未标注，用容错转换器避免整表读取被一条空值打断
     */
    @ExcelProperty(value = "线径",index = 7, converter = LenientBigDecimalConverter.class)
    private BigDecimal wireDiameter;

    @ExcelProperty(value = "线色",index = 8)
    private String color;

    @ExcelProperty(value = "导线标准",index = 9)
    private String wireGauge;

    @ExcelProperty(value = "模块代码",index = 10)
    private String moduleCode;

    @ExcelProperty(value = "针脚定义",index = 11)
    private String definition;

    @ExcelProperty(value = "创建时间",index = 12)
    private LocalDateTime createTime;

    @ExcelProperty(value = "更新时间",index = 13)
    private LocalDateTime updateTime;

    /**
     * Excel 物理行号（1 = 表头，数据自第 2 行起），由 ExcelUtil#readSheetWithRowNo 读入时回填
     * 非「列表下标 + 2」推算（EasyExcel 默认跳过整行空行，下标会前漂）；本类兼作导出模型，必须 @ExcelIgnore
     */
    @ExcelIgnore
    private Integer rowNo;

    /**
     * 是否为占位空值
     *
     * @param value 单元格原值
     * @return 空或占位符返回 true
     */
    public static boolean isPlaceholder(String value) {
        if (value == null) {
            return true;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() || PLACEHOLDERS.contains(trimmed.toUpperCase(Locale.ROOT));
    }

    /**
     * 是否为不完整导线（空孔位占位行）
     *
     * <p>线束接线表把未接线的孔位整行填「-」，线号 / From / 孔位 / To / 孔位 任一缺失
     * 都构不成一条导线：漏判会落成「线号为 -」的垃圾数据，或撞 circuit_wires 的 NOT NULL。
     *
     * @return 构不成导线返回 true
     */
    public boolean isIncompleteWire() {
        return isPlaceholder(wireNo) || isPlaceholder(fromNode) || isPlaceholder(fromPin)
                || isPlaceholder(toNode) || isPlaceholder(toPin);
    }

    /**
     * 把占位符统一归一化为 null，避免「-」被当成真实取值落库
     */
    public void normalizePlaceholders() {
        wireNo = normalize(wireNo);
        wireName = normalize(wireName);
        fromNode = normalize(fromNode);
        fromPin = normalize(fromPin);
        toNode = normalize(toNode);
        toPin = normalize(toPin);
        color = normalize(color);
        wireGauge = normalize(wireGauge);
        moduleCode = normalize(moduleCode);
        definition = normalize(definition);
    }

    private static String normalize(String value) {
        return isPlaceholder(value) ? null : value.trim();
    }

    @Serial
    private static final long serialVersionUID = 1L;
}
