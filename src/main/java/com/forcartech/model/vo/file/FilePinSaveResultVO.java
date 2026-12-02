package com.forcartech.model.vo.file;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "原理图针脚保存结果")
public record FilePinSaveResultVO(
        @Schema(description = "本次保存的去重节点数量") int nodeCount,
        @Schema(description = "保存的结果行数，包含未识别及冲突记录") int savedCount
) {
}
