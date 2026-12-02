package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 边标签属性容器。
 *
 * @author zyj
 * @date 2026/9/15
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6LabelAttrs(X6LabelText label) {
}
