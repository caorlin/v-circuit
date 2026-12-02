package com.forcartech.common.core.color;

import lombok.Getter;

/**
 * 线色识别状态。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 与 circuit_wires.wire_color_status 字段含义一致：1-已映射 2-未识别 3-空。
 */
@Getter
public enum WireColorStatus {

    /** 已识别并映射 */
    MAPPED(1, "已映射"),
    /** 未识别（放行入库，需人工补映射） */
    UNMAPPED(2, "未识别"),
    /** 空值 */
    EMPTY(3, "空");

    private final int code;
    private final String desc;

    WireColorStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }
}
