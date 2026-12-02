package com.forcartech.common.core.split.model;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * 拆分中立模型 · 节点。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 双形态（{@code nodes} 无 data / {@code cells} 有 data）解析后统一到此模型，
 * L1/L2 只认它。{@code raw} 为原始 JSON 子节点，回写时以它为骨架做最小替换，
 * 保证「与源图同形态、不丢样式」。
 * <p><b>不给 {@code X6Node} 加 data 字段</b>：{@code data} 的展平只在本中立模型里做。
 * @param id              节点 id
 * @param shape           原始 shape（未归一，如旧名 {@code circuit-harness}）
 * @param normalizedShape 走 {@code X6Node.normalizeShape} 归一后的 shape（旧名→{@code circuit-power}）
 * @param label           label 文本
 * @param name            {@code data.name}
 * @param componentNumber {@code data.componentNumber}
 * @param dataType        {@code data.type}
 * @param x               左上角 x（可为 null）
 * @param y               左上角 y（可为 null）
 * @param width           宽（可为 null）
 * @param height          高（可为 null）
 * @param ports           端口列表（缺失为空列表）
 * @param raw             原始 JSON 子节点（回写骨架）
 */
public record SplitNode(String id, String shape, String normalizedShape, String label,
                        String name, String componentNumber, String dataType,
                        Double x, Double y, Double width, Double height,
                        List<SplitPort> ports, JsonNode raw) {

    /**
     * 紧凑构造器：{@code ports} 兜底空列表，避免链式调用 NPE。
     */
    public SplitNode {
        ports = ports == null ? List.of() : ports;
    }

    /**
     * 展示名：{@code componentNumber} → {@code name} → {@code label} → {@code id} 依次退回。
     *
     * <p>与接口文档 §3.2「盒子展示名（componentNumber → name → label，退回 id）」同源，
     * 供 conflict / stopAt / sampleXxx 等处统一取展示名，避免各处口径漂移。
     */
    public String displayLabel() {
        if (componentNumber != null && !componentNumber.isBlank()) {
            return componentNumber;
        }
        if (name != null && !name.isBlank()) {
            return name;
        }
        if (label != null && !label.isBlank()) {
            return label;
        }
        return id == null ? "" : id;
    }
}
