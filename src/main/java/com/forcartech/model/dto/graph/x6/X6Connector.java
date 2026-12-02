package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 边的连线器（路径生成方式）。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 仅用于兼容历史数据：双色线副边曾使用
 * {@code {"name":"rounded","args":{"radius":4}}} 走圆角，现所有导线一律直角折线，
 * 引擎不再输出 connector，该字段保留只为反序列化旧 JSON。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6Connector(String name, X6ConnectorArgs args) {
}
