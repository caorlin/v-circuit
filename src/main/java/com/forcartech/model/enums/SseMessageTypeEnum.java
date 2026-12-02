package com.forcartech.model.enums;

import cn.hutool.core.util.StrUtil;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/8/3 11:05
 * @description
 */
@Getter
@RequiredArgsConstructor
public enum SseMessageTypeEnum {
    /**
     * 解压完成
     */
    DECOMPRESS_AGENT_COMPLETE("DECOMPRESS_AGENT_COMPLETE", "解压完成"),

    /**
     * 表格提取中
     */
    EXTRACT_TABLE_AGENT_EXTRACTING("EXTRACT_TABLE_AGENT_EXTRACTING", "表格提取中"),

    /**
     * 表格提取成功
     */
    EXTRACT_TABLE_AGENT_SUCCEED_RESULT("EXTRACT_TABLE_AGENT_SUCCEED_RESULT", "表格提取成功结果"),

    /**
     * 表格提取失败
     */
    EXTRACT_TABLE_AGENT_FAILED_RESULT("EXTRACT_TABLE_AGENT_FAILED_RESULT", "表格提取失败结果"),

    /**
     * 表格提取完成
     */
    EXTRACT_TABLE_AGENT_COMPLETE("EXTRACT_TABLE_AGENT_COMPLETE", "表格提取完成"),

    /**
     * 拓扑图创建结果
     */
    CREATE_TOPOLOGY_GRAPH_AGENT_RESULT("CREATE_TOPOLOGY_GRAPH_AGENT_RESULT", "拓扑图创建结果"),

    /**
     * 电路图生成结果
     */
    GENERATE_CIRCUIT_AGENT_RESULT("GENERATE_CIRCUIT_AGENT_RESULT", "电路图生成结果"),

    /**
     * 生成电路失败
     */
    GENERATE_CIRCUIT_AGENT_FAILED("GENERATE_CIRCUIT_AGENT_FAILED", "生成电路失败"),

    /**
     * 生成电路完成
     */
    GENERATE_CIRCUIT_AGENT_COMPLETE("GENERATE_CIRCUIT_AGENT_COMPLETE", "生成电路完成"),

    /**
     * 全部完成
     */
    ALL_COMPLETE("ALL_COMPLETE", "全部完成"),

    ERROR("ERROR", "异常");

    private final String type;
    private final String desc;

    private static final Map<String, SseMessageTypeEnum> TYPE_REF_TYPE_ENUM_MAP = new HashMap<>();

    static {
        for (SseMessageTypeEnum typeEnum : SseMessageTypeEnum.values()) {
            TYPE_REF_TYPE_ENUM_MAP.put(typeEnum.getType(), typeEnum);
        }
    }

    public static SseMessageTypeEnum getTypeEnum(String type) {
        if (StrUtil.isBlank(type)){
            return null;
        }
        return TYPE_REF_TYPE_ENUM_MAP.get(type);
    }
}
