package com.forcartech.model.enums;

import cn.hutool.core.util.StrUtil;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/7/3 10:45
 * @description 文件解析任务状态枚举
 **/
@Getter
@RequiredArgsConstructor
public enum FileParseTaskStatusEnum {
    /**
     *
     */
    PENDING("pending", "待处理"),
    PARSING("parsing", "解析中"),
    COMPLETED("completed", "已完成"),
    FAILED("failed", "失败"),
    CANCELLED("cancelled", "已取消");


    private final String status;
    private final String desc;

    private final static Map<String, FileParseTaskStatusEnum> STATUS_REF_FILE_PARSE_TASK_STATUS_ENUM_MAP = new HashMap<>();

    static {
        for (FileParseTaskStatusEnum value : FileParseTaskStatusEnum.values()) {
            STATUS_REF_FILE_PARSE_TASK_STATUS_ENUM_MAP.put(value.getStatus(), value);
        }
    }

    public static FileParseTaskStatusEnum getByStatus(String status) {
        if (StrUtil.isBlank(status)) {
            return null;
        }
        return STATUS_REF_FILE_PARSE_TASK_STATUS_ENUM_MAP.get(status);
    }
}
