package com.forcartech.model.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/9/21 15:04
 * @description
 */
@Getter
@RequiredArgsConstructor
public enum StyleTypeEnum {
    //circuit-component/circuit-power-box/circuit-component-incomplete/fuse_box/circuit-ground/circuit-terminal/circuit-twisted/circuit-power
    CIRCUIT_COMPONENT("circuit-component", "组件"),
    CIRCUIT_POWER_BOX("circuit-power-box", "电源框"),
    CIRCUIT_COMPONENT_INCOMPLETE("circuit-component-incomplete", "不完整的组件"),
    CIRCUIT_GROUND("circuit-ground", "搭铁"),
    CIRCUIT_TERMINAL("circuit-terminal", "对插件"),
    CIRCUIT_TWISTED("circuit-twisted", "绞线"),
    CIRCUIT_POWER("circuit-power","电源"),
    FUSE_BOX("fuse_box", "保险丝盒"),
    FUSE("fuse", "保险丝"),
    CIRCUIT_WIRE("circuit-wire", "连线"),
    CIRCUIT_RELAY("circuit-relay", "继电器");

    private final String symbol;
    private final String desc;
    private final static Map<String, StyleTypeEnum> ENUM_MAP = new HashMap<>();

    static {
        for (StyleTypeEnum styleTypeEnum : StyleTypeEnum.values()) {
            ENUM_MAP.put(styleTypeEnum.getSymbol(), styleTypeEnum);
        }
    }

    public static StyleTypeEnum getEnumBySymbol(String symbol) {
        return ENUM_MAP.get(symbol);
    }
}
