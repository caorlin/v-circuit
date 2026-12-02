package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 节点坐标。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 非必填：兼容"模型不出坐标、后端确定性布局"的方案 B。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6Position(Double x, Double y) {

    /**
     * 坐标是否可用。
     *
     * <p>{@code @JsonIgnore} 是必需的：Jackson 会把 {@code isXxx()} 当成布尔属性，
     * 不加注解就会往产物里多写一个 {@code "present": true}（前端并不消费它，纯噪声）。
     */
    @JsonIgnore
    public boolean isPresent() {
        return x != null && y != null;
    }
}
