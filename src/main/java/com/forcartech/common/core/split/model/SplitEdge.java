package com.forcartech.common.core.split.model;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 拆分中立模型 · 边（导线）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 端点统一成 {@code cell + port}（字符串端点 port 置空）。
 * {@code labelsRaw}/{@code attrsRaw}/{@code connectorRaw} 原样保留，回写不丢样式；
 * {@code raw} 为原始 JSON 子节点，回写骨架。
 * <p><b>端点有三种形态，必须区分</b>：
 * <ul>
 *   <li><b>接节点</b>：{@code sourceCell} 是节点 id；</li>
 *   <li><b>浮空</b>：{@code sourceCell == null}，原始端点是坐标 {@code {x,y}}
 *       （前端手画线束的六根线就是这种，两端不接任何元件）；</li>
 *   <li><b>挂在另一条边上</b>：{@code sourceCell} 是<b>另一条边的 id</b>，
 *       配 {@code anchor.name=harnessAttachRatio}（导线上的 T 形接线）。</li>
 * </ul>
 * 后两种的 {@code cell} 都不能拿去和节点集合比对，否则会被误判成「跨区缺失端」而生成
 * 无意义的 {@code __split_stub__} 端子（真实主图上保险丝盒的供电竖边就是这么丢的）。
 * <p>{@code sourceRaw}/{@code targetRaw} 保存原始端点节点，{@code endpointsRewritten=false}
 * 时回写<b>原样输出</b>，保证坐标与 {@code anchor} 不被压成 {@code {"cell":null}}。
 * <p>{@code id} 若源图未提供（形态 A 的后端产物边无 id），解析时按源顺序合成
 * {@code e<下标>}，用于 {@code __split_stub__<边id>__<序号>} 命名，保证确定性。
 *
 * @param id                 边 id（源图缺失时合成 {@code e<下标>}）
 * @param sourceCell         source 端点 cell（节点 id；挂在边上时是<b>边 id</b>；浮空时为 null）
 * @param sourcePort         source 端点端口 id（可为 null）
 * @param targetCell         target 端点 cell（同上）
 * @param targetPort         target 端点端口 id（可为 null）
 * @param labelsRaw          原始 labels 节点
 * @param attrsRaw           原始 attrs 节点
 * @param connectorRaw       原始 connector 节点
 * @param raw                原始 JSON 子节点（回写骨架）
 * @param harnessId          所属手画线束分组 id（{@code data.harnessId}，非线束为 null）
 * @param harness            是否手画线束边（{@code data.isHarness} 或有 {@code harnessId}）
 * @param wireNumber         线号（{@code data.wireNumber}，退回 {@code data.label}）
 * @param sourceRaw          原始 source 端点节点（可为 null）
 * @param targetRaw          原始 target 端点节点（可为 null）
 * @param endpointsRewritten 端点是否被切图改写过（true 时回写用 cell/port，不再用原始端点）
 */
public record SplitEdge(String id, String sourceCell, String sourcePort,
                        String targetCell, String targetPort,
                        JsonNode labelsRaw, JsonNode attrsRaw, JsonNode connectorRaw, JsonNode raw,
                        String harnessId, boolean harness, String wireNumber,
                        JsonNode sourceRaw, JsonNode targetRaw, boolean endpointsRewritten) {

    /**
     * 从原始 JSON 派生线束字段，构造一条「未被改写」的边。
     *
     * @param id         边 id
     * @param sourceCell source 端点 cell
     * @param sourcePort source 端点 port
     * @param targetCell target 端点 cell
     * @param targetPort target 端点 port
     * @param labelsRaw  原始 labels
     * @param attrsRaw   原始 attrs
     * @param connectorRaw 原始 connector
     * @param raw        原始边 JSON
     * @param sourceRaw  原始 source 端点 JSON
     * @param targetRaw  原始 target 端点 JSON
     * @return 中立边
     */
    public static SplitEdge of(String id, String sourceCell, String sourcePort,
                               String targetCell, String targetPort,
                               JsonNode labelsRaw, JsonNode attrsRaw, JsonNode connectorRaw, JsonNode raw,
                               JsonNode sourceRaw, JsonNode targetRaw) {
        JsonNode data = raw == null ? null : raw.get("data");
        String harnessId = text(data, "harnessId");
        boolean isHarness = data != null && data.path("isHarness").asBoolean(false);
        String wireNumber = text(data, "wireNumber");
        if (wireNumber == null || wireNumber.isBlank()) {
            wireNumber = text(data, "label");
        }
        return new SplitEdge(id, sourceCell, sourcePort, targetCell, targetPort,
                labelsRaw, attrsRaw, connectorRaw, raw,
                harnessId, isHarness || harnessId != null, wireNumber, sourceRaw, targetRaw, false);
    }

    /**
     * source 端是否浮空（端点是坐标，不接任何 cell）。
     */
    public boolean freeSource() {
        return isBlank(sourceCell);
    }

    /**
     * target 端是否浮空。
     */
    public boolean freeTarget() {
        return isBlank(targetCell);
    }

    /**
     * 两端都浮空：手画线束的进线就是这种形态（一整束平行线，不接元件）。
     */
    public boolean floating() {
        return freeSource() && freeTarget();
    }

    /**
     * 把 source 端改接到端子占位节点（跨区线），并标记端点已改写。
     *
     * @param stubId {@code __split_stub__} 节点 id
     * @return 新边（其余字段原样带出；port 清空，占位节点不带端口）
     */
    public SplitEdge withSourceStub(String stubId) {
        return rewritten(stubId, null, targetCell, targetPort);
    }

    /**
     * 把 target 端改接到端子占位节点（跨区线）。
     *
     * @param stubId {@code __split_stub__} 节点 id
     * @return 新边
     */
    public SplitEdge withTargetStub(String stubId) {
        return rewritten(sourceCell, sourcePort, stubId, null);
    }

    private SplitEdge rewritten(String newSourceCell, String newSourcePort,
                                String newTargetCell, String newTargetPort) {
        return new SplitEdge(id, newSourceCell, newSourcePort, newTargetCell, newTargetPort,
                labelsRaw, attrsRaw, connectorRaw, raw,
                harnessId, harness, wireNumber, sourceRaw, targetRaw, true);
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        return value == null || value.isNull() || !value.isValueNode() ? null : value.asText();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
