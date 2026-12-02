package com.forcartech.common.core.layout.engine;

import java.util.List;

/**
 * 归一化后的布局输入。
 *
 * @author zyj
 * @date 2026/9/16
 * @description {@link #warnings} 收集数据层面的异常（补建节点、绞接点拆分冲突、
 * 端口 group 二着色冲突等），由调用方打进日志；不抛异常，避免一条脏数据阻断整张图。
 * vehicleModelId 用于按车型解析线色字典，为空按通用模板处理。
 */
public record LayoutInput(List<LayoutNode> nodes, List<LayoutWire> wires, List<String> warnings,
                          Long vehicleModelId) {

    public LayoutInput {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        wires = wires == null ? List.of() : List.copyOf(wires);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    /**
     * 不带车型的构造：按通用模板解析线色，供单测与不关心线色的调用方使用。
     */
    public LayoutInput(List<LayoutNode> nodes, List<LayoutWire> wires, List<String> warnings) {
        this(nodes, wires, warnings, null);
    }

    public boolean isEmpty() {
        return nodes.isEmpty();
    }
}
