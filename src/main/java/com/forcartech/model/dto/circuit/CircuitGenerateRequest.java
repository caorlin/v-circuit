package com.forcartech.model.dto.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @author zyj
 * @date 2026/8/21 11:49
 * @description
 */
@Data
@Schema(description = "电路生成请求模型")
public class CircuitGenerateRequest implements Serializable {
    @Schema(description = "文件元数据ID")
    private Long fileMetadataId;
    @Schema(description = "关键词规则")
    private List<KeywordRule> keywordRule;

    @Serial
    private static final long serialVersionUID = 1L;
}
