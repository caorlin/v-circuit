package com.forcartech.model.enums;

import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.StrUtil;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/9/3 18:05
 * @description 电路图状态枚举
 **/
@Getter
@RequiredArgsConstructor
public enum CircuitDiagramStatusEnum {

    /**
     * 未开始
     */
    NOT_STARTED("NOT_STARTED", "未开始"),
    /**
     * 进行中
     */
    IN_PROGRESS("IN_PROGRESS", "进行中"),
    /**
     * 已完成
     */
    COMPLETED("COMPLETED", "已完成"),
    /**
     * 失败
     */
    FAILED("FAILED", "失败");

    private final String status;
    private final String desc;

    private static final Map<String, CircuitDiagramStatusEnum> STATUS_REF_CIRCUIT_DIAGRAM_STATUS_ENUM_MAP = new HashMap<>();

    static {
        for (CircuitDiagramStatusEnum value : CircuitDiagramStatusEnum.values()) {
            STATUS_REF_CIRCUIT_DIAGRAM_STATUS_ENUM_MAP.put(value.getStatus(), value);
        }
    }

    public static CircuitDiagramStatusEnum getByStatus(String status) {
        if (CharSequenceUtil.isBlank(status)) {
            return null;
        }
        return STATUS_REF_CIRCUIT_DIAGRAM_STATUS_ENUM_MAP.get(status);
    }
}
