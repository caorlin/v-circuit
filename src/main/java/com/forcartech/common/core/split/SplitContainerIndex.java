package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitContainerConflict;
import com.forcartech.common.core.split.model.SplitNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 拆分中立模型 · 保险丝盒容器索引（L0，服务 I8、§3.7）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description {@code shape} 归一后为 {@code fuse-box} 的保险丝盒，若盒内圈进了元件
 * （判定口径 = 元件几何中心落在盒矩形内，<b>不看连线</b>）才算容器：
 * 不进 {@code nodeIds}、不计 {@code totalNodes}、不作种子、不被穿越。
 * 空盒（盒内没圈进元件、自己接了线的保险盒）按普通元件参与分组，不丢。
 * <p><b>盒节点永不作为成员</b>（F2，I8）：几何重叠的盒不会互相成为对方成员。
 */
public final class SplitContainerIndex {

    /** 保险丝盒归一化 shape（{@code X6Node.normalizeShape("fuse_box")} = {@code fuse-box}） */
    private static final String NORMALIZED_FUSE_BOX = "fuse-box";

    private final Map<String, List<String>> members = new LinkedHashMap<>();

    private SplitGraph graph;

    private SplitContainerIndex() {
    }

    /**
     * 在图上构建容器索引。
     */
    public static SplitContainerIndex of(SplitGraph graph) {
        SplitContainerIndex index = new SplitContainerIndex();
        index.graph = graph;
        index.build(graph);
        return index;
    }

    private void build(SplitGraph graph) {
        List<SplitNode> nodes = graph.source().nodes();
        for (SplitNode box : nodes) {
            if (!NORMALIZED_FUSE_BOX.equals(box.normalizedShape())) {
                continue;
            }
            if (box.x() == null || box.y() == null || box.width() == null || box.height() == null) {
                continue;
            }
            List<String> member = new ArrayList<>();
            for (SplitNode node : nodes) {
                if (node.id() == null || node.id().equals(box.id())) {
                    continue;
                }
                // F2（I8）：盒节点永不作为成员。否则两个几何重叠的盒会互相成为对方成员
                // （实测 membersOf(BOX1)=[BOX2, M1, M2, M3]），令盒节点进 nodeIds、违反 I8。
                if (NORMALIZED_FUSE_BOX.equals(node.normalizedShape())) {
                    continue;
                }
                if (node.x() == null || node.y() == null || node.width() == null || node.height() == null) {
                    continue;
                }
                double centerX = node.x() + node.width() / 2;
                double centerY = node.y() + node.height() / 2;
                if (centerX >= box.x() && centerX <= box.x() + box.width()
                        && centerY >= box.y() && centerY <= box.y() + box.height()) {
                    member.add(node.id());
                }
            }
            if (!member.isEmpty()) {
                members.put(box.id(), member);
            }
        }
    }

    /**
     * 是否容器盒。
     */
    public boolean isContainer(String nodeId) {
        return nodeId != null && members.containsKey(nodeId);
    }

    /**
     * 容器盒 id 集合（保序）。
     */
    public Set<String> containerIds() {
        return new LinkedHashSet<>(members.keySet());
    }

    /**
     * 盒内元件 id 列表（保源顺序）。
     */
    public List<String> membersOf(String containerId) {
        List<String> list = members.get(containerId);
        return list == null ? List.of() : new ArrayList<>(list);
    }

    /**
     * 计算「被拆散到多个分区的保险丝盒」冲突（I8、§3.7）。
     *
     * <p>仅当某盒的盒内元件落到 <b>≥2 个分区</b>时才产出一条告知项；
     * {@code groupKeys}/{@code groupNames} 的顺序与传入的分组顺序一致
     * （由调用方在分组排序后按最终顺序传入，即可满足「顺序与 groups 一致」）。
     *
     * @param groupKeyToName 分区 key → 分区名（保序）
     * @param groupMembers   分区 key → 成员元件 id（保序）
     * @return 冲突列表（按盒子出现顺序）
     */
    public List<SplitContainerConflict> conflictsFor(Map<String, String> groupKeyToName,
                                                     Map<String, List<String>> groupMembers) {
        List<SplitContainerConflict> result = new ArrayList<>();
        for (Map.Entry<String, List<String>> boxEntry : members.entrySet()) {
            String boxId = boxEntry.getKey();
            List<String> boxMembers = boxEntry.getValue();
            Set<String> memberSet = new LinkedHashSet<>(boxMembers);
            LinkedHashMap<String, List<String>> membersByGroup = new LinkedHashMap<>();
            for (Map.Entry<String, List<String>> group : groupMembers.entrySet()) {
                List<String> hit = new ArrayList<>();
                for (String nodeId : group.getValue()) {
                    if (memberSet.contains(nodeId)) {
                        hit.add(nodeId);
                    }
                }
                if (!hit.isEmpty()) {
                    membersByGroup.put(group.getKey(), hit);
                }
            }
            if (membersByGroup.size() < 2) {
                continue;
            }
            List<String> groupKeys = new ArrayList<>(membersByGroup.keySet());
            List<String> groupNames = new ArrayList<>();
            for (String key : groupKeys) {
                groupNames.add(groupKeyToName.getOrDefault(key, key));
            }
            List<String> sampleLabels = new ArrayList<>();
            for (String nodeId : boxMembers) {
                if (sampleLabels.size() >= 5) {
                    break;
                }
                sampleLabels.add(labelOf(nodeId));
            }
            result.add(new SplitContainerConflict(boxId, labelOf(boxId), boxMembers.size(),
                    groupKeys, groupNames, sampleLabels));
        }
        return result;
    }

    private String labelOf(String nodeId) {
        if (graph == null) {
            return nodeId == null ? "" : nodeId;
        }
        SplitNode node = graph.source().node(nodeId);
        return node == null ? (nodeId == null ? "" : nodeId) : node.displayLabel();
    }
}
