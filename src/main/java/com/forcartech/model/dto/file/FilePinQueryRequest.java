package com.forcartech.model.dto.file;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "原理图针脚查询和保存请求")
public record FilePinQueryRequest(
        @Schema(description = "要查询的图纸编号列表") List<String> nodeCodes
) {
}
