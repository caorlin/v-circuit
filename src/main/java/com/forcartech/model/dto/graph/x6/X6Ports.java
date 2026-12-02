package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * 节点端口集合。
 *
 * @author zyj
 * @date 2026/9/15
 * @description AI 只输出 items（id/group/definition），ports.groups 由前端模板提供。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6Ports(List<X6PortItem> items) {

    public List<X6PortItem> items() {
        return items == null ? List.of() : items;
    }
}
