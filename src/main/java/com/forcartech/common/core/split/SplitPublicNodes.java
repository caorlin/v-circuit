package com.forcartech.common.core.split;

import com.forcartech.common.core.layout.engine.LayoutConstants;
import com.forcartech.common.core.split.model.SplitNode;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 拆分中立模型 · 公共节点索引（L0，服务 M4 不变量 I14）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description <b>公共节点</b>＝被多个功能系统共用的图元：边界三类（电源 / 搭铁 / 插件端子）、
 * 绞接点、保险丝盒容器盒。
 * <p>为什么必须单独建索引：真实主图 34 节点里公共节点占 27 个（15 端子 + 12 绞接点 + 1 保险丝盒），
 * 香氛 / 无线充 / 冰箱 / 氛围灯四个系统全部挂在同一束绞接点上。若沿电气连通无脑追踪（现状 KEYWORD/AI），
 * 四组会各自收进 14/20/11/10 个元件、两两重叠 7~12 个 —— 等于把整图复制四份。
 * <p><b>I14：公共节点「纳入但不穿透」</b>——它进本组（各子图各放一份副本，图才读得通），
 * 但不再沿它继续扩散，归属到此为止。实测该口径下四组 4/11/5/4，两两重叠 <b>0</b>。
 */
public final class SplitPublicNodes {

    private final SplitGraph graph;
    private final SplitBoundary boundary;
    private final Set<String> publicIds = new LinkedHashSet<>();

    private SplitPublicNodes(SplitGraph graph) {
        this.graph = graph;
        this.boundary = graph.boundary();
    }

    /**
     * 在图上构建公共节点索引。
     */
    public static SplitPublicNodes of(SplitGraph graph) {
        SplitPublicNodes index = new SplitPublicNodes(graph);
        index.build();
        return index;
    }

    private void build() {
        for (String nodeId : graph.nodeIds()) {
            if (isPublic(nodeId)) {
                publicIds.add(nodeId);
            }
        }
    }

    /**
     * 是否公共节点。
     */
    public boolean isPublic(String nodeId) {
        if (nodeId == null) {
            return false;
        }
        // ① 边界三类：电源 / 搭铁 / 插件端子
        if (boundary.kindOf(nodeId) != SplitBoundary.BoundaryKind.NONE) {
            return true;
        }
        // ② 保险丝盒容器盒（M2：盒内成员按几何包含，盒本身是公共载体）
        if (graph.containerIndex().isContainer(nodeId)) {
            return true;
        }
        // ③ 绞接点（一个绞接点实例常被十几个系统共用）
        SplitNode node = graph.source().node(nodeId);
        if (node == null) {
            return false;
        }
        if (LayoutConstants.SHAPE_HINGE.equals(node.normalizedShape())) {
            return true;
        }
        String type = node.dataType();
        return type != null && type.toLowerCase(Locale.ROOT).contains("hinge");
    }

    /**
     * 公共节点 id 集合（保序）。
     */
    public Set<String> ids() {
        return new LinkedHashSet<>(publicIds);
    }
}
