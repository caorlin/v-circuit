package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 线的绘制属性。
 *
 * @author zyj
 * @date 2026/9/15
 * @description {@code targetMarker} 声明为 Object：字段缺失与显式 null 都表示"无箭头"，
 * 一旦是字符串/对象（如 "block"）即为违规（rule 6）。
 * <p>{@code strokeWidth} 用 Double 而非 Integer：双色线副边按设计口径是 0.8，
 * Integer 只能表达整数、会把内层线强行拉粗到 1。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6LineAttrs(String stroke, Double strokeWidth, Object targetMarker) {

    /**
     * 是否带箭头。只有字段缺失或显式 null 才算无箭头。
     */
    public boolean hasArrow() {
        return targetMarker != null;
    }
}
