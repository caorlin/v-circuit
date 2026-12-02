package com.forcartech.model.dto.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @author zyj
 * @date 2026/8/21 13:44
 * @description
 */
@Data
public class KeywordRule implements Serializable {
    @Schema(description = "系统名称")
    private String systemName;
    @Schema(description = "关键词列表")
    private List<String> keywords;

    @Serial
    private static final long serialVersionUID = 1L;
}
