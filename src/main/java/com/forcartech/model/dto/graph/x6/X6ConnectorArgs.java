package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 连线器参数。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 只声明当前用到的 {@code radius}；其余参数由前端 X6 读取，多出的字段不影响渲染。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6ConnectorArgs(Double radius) {
}
