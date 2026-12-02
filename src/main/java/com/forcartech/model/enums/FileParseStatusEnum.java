package com.forcartech.model.enums;

import cn.hutool.core.util.StrUtil;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/7/3 14:30
 * @description 文件解析状态枚举
 **/
@Getter
@RequiredArgsConstructor
public enum FileParseStatusEnum {
    /**
     *
     */
    NONE("none", "未解析"),
    PARSING("parsing", "解析中"),
    COMPLETED("completed", "已完成"),
    FAILED("failed", "失败");


    private final String status;
    private final String desc;

    private final static Map<String, FileParseStatusEnum> STATUS_REF_FILE_PARSE_STATUS_ENUM_MAP = new HashMap<>();

    static {
        for (FileParseStatusEnum value : FileParseStatusEnum.values()) {
            STATUS_REF_FILE_PARSE_STATUS_ENUM_MAP.put(value.getStatus(), value);
        }
    }

    public static FileParseStatusEnum getByStatus(String status) {
        if (StrUtil.isBlank(status)) {
            return null;
        }
        return STATUS_REF_FILE_PARSE_STATUS_ENUM_MAP.get(status);
    }
}
