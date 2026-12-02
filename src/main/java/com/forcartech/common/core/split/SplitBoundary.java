package com.forcartech.common.core.split;

import com.forcartech.common.core.layout.engine.LayoutConstants;
import com.forcartech.common.core.split.model.SplitNode;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 拆分中立模型 · 边界三类判定（L0，服务 I2、I4、I5）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 边界只有三类：电源（两类图元，只调 {@link SplitPowerIndex}）、搭铁、插件端子。
 * <p><b>明确不含「度 ≤ 1 的线尾」</b>：否则单引脚元件（画布节点 = 元件 + 引脚，度 = 1 是常态）
 * 当不上种子、关键词整批失配（防漂移 §4.3 反例）。
 * <p>插件端子<b>是边界但可以当种子</b>（I4）；电源（两类图元）与搭铁<b>不可当种子</b>。
 */
public final class SplitBoundary {

    /**
     * 边界种类。
     */
    public enum BoundaryKind {
        /** 电源（{@code circuit-power} 节点或电源框） */
        POWER,
        /** 搭铁 */
        GROUND,
        /** 插件端子 */
        TERMINAL,
        /** 非边界 */
        NONE
    }

    private final SplitGraph graph;
    private final SplitPowerIndex powerIndex;
    private final Map<String, BoundaryKind> kinds = new LinkedHashMap<>();

    private SplitBoundary(SplitGraph graph) {
        this.graph = graph;
        this.powerIndex = graph.powerIndex() != null ? graph.powerIndex() : SplitPowerIndex.of(graph);
    }

    /**
     * 在图上构建边界索引。
     */
    public static SplitBoundary of(SplitGraph graph) {
        SplitBoundary boundary = new SplitBoundary(graph);
        boundary.build();
        return boundary;
    }

    private void build() {
        for (SplitNode node : graph.source().nodes()) {
            if (node.id() == null) {
                continue;
            }
            kinds.put(node.id(), computeKind(node));
        }
    }

    private BoundaryKind computeKind(SplitNode node) {
        if (powerIndex.isPower(node.id())) {
            return BoundaryKind.POWER;
        }
        String shape = node.normalizedShape();
        if (LayoutConstants.SHAPE_GROUND.equals(shape) || containsAny(node.dataType(), "ground", "搭铁")) {
            return BoundaryKind.GROUND;
        }
        if (LayoutConstants.SHAPE_TERMINAL.equals(shape) || containsAny(node.dataType(), "terminal", "plugin")) {
            return BoundaryKind.TERMINAL;
        }
        return BoundaryKind.NONE;
    }

    /**
     * 取节点边界种类。
     */
    public BoundaryKind kindOf(String nodeId) {
        return kinds.getOrDefault(nodeId, BoundaryKind.NONE);
    }

    /**
     * 是否边界。
     */
    public boolean isBoundary(String nodeId) {
        return kindOf(nodeId) != BoundaryKind.NONE;
    }

    /**
     * 是否「不可当种子」的边界（电源 / 搭铁；插件端子可当种子）。
     */
    public boolean isNonSeedBoundary(String nodeId) {
        BoundaryKind kind = kindOf(nodeId);
        return kind == BoundaryKind.POWER || kind == BoundaryKind.GROUND;
    }

    private static boolean containsAny(String text, String... keywords) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String upper = text.toUpperCase(Locale.ROOT);
        for (String keyword : keywords) {
            if (text.contains(keyword) || upper.contains(keyword.toUpperCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
