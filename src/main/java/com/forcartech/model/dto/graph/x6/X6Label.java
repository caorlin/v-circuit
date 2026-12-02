package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 边标签。
 *
 * @author zyj
 * @date 2026/9/15
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6Label(X6LabelAttrs attrs, Double position) {

    /**
     * 标签文本（线色/线径），取不到时返回空串。
     */
    public String text() {
        if (attrs == null || attrs.label() == null || attrs.label().text() == null) {
            return "";
        }
        return attrs.label().text();
    }
}
