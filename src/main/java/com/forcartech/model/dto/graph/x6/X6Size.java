package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 节点渲染尺寸（宽 × 高）。
 *
 * @author zyj
 * @date 2026/9/16
 * @description
 * <p>可选字段：确定性布局引擎会按框内文字的实际宽度算出自适应尺寸并下发，
 * 前端 {@code CircuitDiagramViewer.vue} 的 {@code resolveLayoutSize()} / {@code addX6Node()}
 * 都是 {@code item.size || SHAPE_SIZES[shape]} —— <b>下发值优先于前端内置表</b>，
 * 从而保证「后端算坐标用的尺寸」与「前端渲染用的尺寸」永远是同一个值。
 * <p>AI 路径不产出该字段（{@code null}），由序列化时跳过，前端回退到 {@code SHAPE_SIZES}。
 * <p><b>勿加 {@code isXxx()} 方法</b>：Jackson 会把无 {@code @JsonIgnore} 的布尔方法当成属性写进产物
 * （{@link X6Position#isPresent()} 踩过这个坑）。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6Size(Double width, Double height) {
}
