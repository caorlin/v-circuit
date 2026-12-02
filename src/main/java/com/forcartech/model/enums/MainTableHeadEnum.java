package com.forcartech.model.enums;

import cn.hutool.core.util.StrUtil;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/7/28
 * @description 主表表头枚举
 **/
@Getter
@RequiredArgsConstructor
public enum MainTableHeadEnum {
    /**
     *
     */
    LINE_NUMBER("线号"),
    CROSS_SECTION_AREA("截面积"),
    COLOR("颜色"),
    WIRE_STANDARD("导线标准"),
    LENGTH("长度"),
    FROM("From"),
    HOLE_POSITION("孔位"),
    LEFT_HOLE_POSITION("左孔位"),
    RIGHT_HOLE_POSITION("右孔位"),
    WIRE_DIAMETER("线径"),
    WIRE_COLOR("线色"),
    WIRE_LENGTH("线长"),
    TO("To"),
    MODULE_CODE("模块代码"),
    ;

    private final String label;

    /**
     * 获取所有标签的列表
     */
    public static List<String> allLabels() {
        return Arrays.stream(values())
                .map(MainTableHeadEnum::getLabel)
                .toList();
    }

    private static final Map<String, MainTableHeadEnum> LABEL_REF_MAIN_TABLE_HEAD_ENUM_MAP = new HashMap<>();

    static {
        for (MainTableHeadEnum value : MainTableHeadEnum.values()) {
            LABEL_REF_MAIN_TABLE_HEAD_ENUM_MAP.put(value.getLabel(), value);
        }
    }

    public static MainTableHeadEnum getByLabel(String label) {
        if (StrUtil.isBlank(label)) {
            return null;
        }
        return LABEL_REF_MAIN_TABLE_HEAD_ENUM_MAP.get(label);
    }
}