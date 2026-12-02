package com.forcartech.model.enums;

import cn.hutool.core.util.StrUtil;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/7/2 15:02
 * @description 文件状态枚举
 **/
@Getter
@RequiredArgsConstructor
public enum FileStatusEnum {
    /**
     *
     */
    PENDING("pending", "待处理"),
    UPLOADING("uploading", "上传中"),
    UPLOADED("uploaded", "上传完成"),
    EXTRACTING("extracting", "解压中"),
    COMPLETED("completed", "已完成"),
    FAILED("failed", "失败");


    private final String status;
    private final String desc;

    private final static Map<String, FileStatusEnum> STATUS_REF_FILE_STATUS_ENUM_MAP = new HashMap<>();

    static {
        for (FileStatusEnum value : FileStatusEnum.values()) {
            STATUS_REF_FILE_STATUS_ENUM_MAP.put(value.getStatus(), value);
        }
    }

    public static FileStatusEnum getByStatus(String status) {
        if (StrUtil.isBlank(status)) {
            return null;
        }
        return STATUS_REF_FILE_STATUS_ENUM_MAP.get(status);
    }
}
