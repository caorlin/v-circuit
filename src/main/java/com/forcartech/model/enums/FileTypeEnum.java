package com.forcartech.model.enums;

import cn.hutool.core.util.StrUtil;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * @author zyj
 * @date 2026/7/2 15:02
 * @description 文件上传类型枚举
 **/
@Getter
@RequiredArgsConstructor
public enum FileTypeEnum {
    /**
     *
     */
    PDF("pdf", "PDF文件"),
    ARCHIVE("archive", "压缩文件"),
    ;


    private final String type;
    private final String desc;

    private final static Map<String, FileTypeEnum> TYPE_REF_FILE_UPLOAD_TYPE_ENUM_MAP = new HashMap<>();

    static {
        for (FileTypeEnum value : FileTypeEnum.values()) {
            TYPE_REF_FILE_UPLOAD_TYPE_ENUM_MAP.put(value.getType(), value);
        }
    }

    public static FileTypeEnum getByType(String type) {
        if (StrUtil.isBlank(type)) {
            return null;
        }
        return TYPE_REF_FILE_UPLOAD_TYPE_ENUM_MAP.get(type);
    }
}
