package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 边端点。
 *
 * @author zyj
 * @date 2026/9/15
 * @description {@code port} 必须等于目标节点 {@code ports.items[].id} 的原始值（不是 group 名）；
 * 绞接点侧无端口，此时 port 可为空。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6Terminal(String cell, String port) {
}
