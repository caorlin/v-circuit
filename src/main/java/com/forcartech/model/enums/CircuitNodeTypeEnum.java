package com.forcartech.model.enums;

import cn.hutool.core.util.StrUtil;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/8/4 11:58
 * @description
 */
@Getter
@RequiredArgsConstructor
public enum CircuitNodeTypeEnum {
    /**
     *
     */
    COMPONENT("component", "元件"),
    HINGE("hinge", "绞接点"),
    PLUGIN("plugin", "对插件"),
    GROUND("ground", "接地点"),
    PARTIAL_COMPONENT("partial_component", "部分节点"),
    FUSE("fuse", "保险盒"),
    /**
     * 电源（2026-09-23 由「线束图元」改名而来；旧图 JSON 里 shape 仍是 circuit-harness，
     * 由 {@code X6Node.normalizeShape} 归一到 circuit-power）
     */
    POWER("power", "电源"),
    ;

    private final String type;
    private final String desc;

    private static final Map<String, CircuitNodeTypeEnum> ENUM_MAP = new HashMap<>();

    private static final Map<String, CircuitNodeTypeEnum> DESC_REF_CIRCUIT_NODE_TYPE_ENUM_MAP = new HashMap<>();

    static {
        for (CircuitNodeTypeEnum value : CircuitNodeTypeEnum.values()) {
            ENUM_MAP.put(value.type, value);
            DESC_REF_CIRCUIT_NODE_TYPE_ENUM_MAP.put(value.desc, value);
        }
    }

    public static CircuitNodeTypeEnum getByType(String type) {
        if (type == null) {
            return null;
        }
        return ENUM_MAP.get(type);
    }

    /**
     * 根据中文描述获取枚举
     *
     * @param desc 中文描述，如：元件、对插件
     * @return 匹配的枚举，未匹配返回 null
     */
    public static CircuitNodeTypeEnum getByDesc(String desc) {
        if (StrUtil.isBlank(desc)) {
            return null;
        }
        return DESC_REF_CIRCUIT_NODE_TYPE_ENUM_MAP.get(desc.trim());
    }
}
