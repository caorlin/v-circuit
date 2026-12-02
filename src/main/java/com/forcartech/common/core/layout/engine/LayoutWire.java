package com.forcartech.common.core.layout.engine;

import lombok.Getter;

import java.math.BigDecimal;

/**
 * 布局引擎的导线模型。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 一条 {@code CircuitGraph.CircuitWires} 对应一条 {@code LayoutWire}；
 * 双色线在输出阶段会展开为主边 + 副边两条 X6 边，但在布局阶段只算一条连通关系。
 * <p>绞接点拆分产生的串联线（{@link #serialLink}）不是真实导线：只画灰色实线、无颜色标签。
 */
@Getter
public class LayoutWire {

    /** 线号（{@code circuit_wires.wire_no}） */
    private final String wireNo;

    /** 起点节点 id */
    private final String sourceId;

    /** 终点节点 id */
    private final String targetId;

    /** 起点端口 id；绞接点侧为 null（该端不指定端口） */
    private final String sourcePortId;

    /** 终点端口 id；绞接点侧为 null */
    private final String targetPortId;

    /** 历史整线定义，兼容旧格式输入。端口各自的功能保存在 LayoutNode.Port。 */
    private final String definition;

    /** 线色编码，单色如 {@code L}，双色如 {@code P/L} */
    private final String colorCode;

    /** 截面积（线径） */
    private final BigDecimal area;

    /** 是否为绞接点串联线 */
    private final boolean serialLink;

    public LayoutWire(String wireNo, String sourceId, String targetId,
                      String sourcePortId, String targetPortId,
                      String definition, String colorCode, BigDecimal area, boolean serialLink) {
        this.wireNo = wireNo;
        this.sourceId = sourceId;
        this.targetId = targetId;
        this.sourcePortId = sourcePortId;
        this.targetPortId = targetPortId;
        this.definition = definition;
        this.colorCode = colorCode;
        this.area = area;
        this.serialLink = serialLink;
    }

    /** 该导线是否指定了起点端口 */
    public boolean sourceHasPort() {
        return sourcePortId != null;
    }

    /** 该导线是否指定了终点端口 */
    public boolean targetHasPort() {
        return targetPortId != null;
    }

    /** 端点数（不含串联线）：正常导线恒为 2 */
    public int endpointCount() {
        return (sourceHasPort() ? 1 : 0) + (targetHasPort() ? 1 : 0);
    }

    /** 展平后的键，用于去重与日志 */
    public String key() {
        return wireNo + ":" + sourceId + "->" + targetId;
    }
}
