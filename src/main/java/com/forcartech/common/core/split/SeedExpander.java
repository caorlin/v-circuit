package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.AiPlanDraft;
import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitGroupDraft;
import com.forcartech.common.core.split.model.SplitNode;
import com.forcartech.model.enums.SplitBasisEnum;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 三类种子 → {@code nodeIds/edgeIds} 的确定性展开（服务 §2.2、S10，I1/I3/I5/I10）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description <b>防编造 id 的关键</b>：AI 只出 {@code {keywords,nodeNos,units}}，
 * 由本类用确定性追踪器展开；<b>AI 给的 id 一律不信任</b>（{@link AiPlanDraft} 契约里就没有 id 字段）。
 * <ul>
 *   <li>① keywords：复用 {@link KeywordMatcher} 匹配 + 沿线追踪（纳入不穿越，I5），与 {@link CircuitTracePlanner} 同源；</li>
 *   <li>② nodeNos：{@code componentNumber}/{@code label}/{@code name} 精确等于命中；</li>
 *   <li>③ units：{@code U{k}} → {@code circuitUnits().get(k-1)}（1 基，<b>越界判空</b>）；</li>
 *   <li>④ 三类种子全落空 → 空分区丢弃并记 {@code unmatchedSeeds}（前缀 {@code kw:}/{@code no:}/{@code unit:}）。</li>
 * </ul>
 * 确定性（I10）：全程 {@code LinkedHashSet}/{@code ArrayDeque} + 显式源序。
 */
@Component
public final class SeedExpander {

    /** 单元号正则：{@code U1..Un} */
    private static final Pattern UNIT_ID = Pattern.compile("^U(\\d+)$");
    /** AI 分区 key 前缀（后端重编，不信 AI） */
    private static final String KEY_PREFIX = "ai:";
    /** {@code stopAtLabels} 上限 */
    private static final int STOP_LABEL_MAX = 3;
    /** 空名兜底 */
    private static final String DEFAULT_NAME = "AI分区";

    /**
     * 展开结果。
     *
     * @param parts         展开后的分区草案（保序）
     * @param emptyParts    被丢弃的空分区 key（保序）
     * @param unmatchedSeeds 未命中种子（{@code kw:}/{@code no:}/{@code unit:} 前缀，保序）
     */
    public record ExpandResult(List<SplitGroupDraft> parts, List<String> emptyParts, List<String> unmatchedSeeds) {

        /**
         * 紧凑构造器：列表兜底不可变。
         */
        public ExpandResult {
            parts = parts == null ? List.of() : List.copyOf(parts);
            emptyParts = emptyParts == null ? List.of() : List.copyOf(emptyParts);
            unmatchedSeeds = unmatchedSeeds == null ? List.of() : List.copyOf(unmatchedSeeds);
        }
    }

    /**
     * 确定性展开。
     *
     * @param draft 种子版计划
     * @param graph 中立图（L0）
     * @return 展开结果
     */
    public ExpandResult expand(AiPlanDraft draft, SplitGraph graph) {
        List<SplitGroupDraft> parts = new ArrayList<>();
        List<String> emptyParts = new ArrayList<>();
        List<String> unmatchedSeeds = new ArrayList<>();
        if (draft == null || graph == null) {
            return new ExpandResult(parts, emptyParts, unmatchedSeeds);
        }

        SplitGraphSource source = graph.source();
        SplitBoundary boundary = graph.boundary();
        SplitPublicNodes publicNodes = SplitPublicNodes.of(graph);
        /** 已认领：非公共元件 → 分区下标（先到先得，I15；公共节点各区可作副本共享） */
        LinkedHashMap<String, Integer> claimed = new LinkedHashMap<>();
        List<AiPlanDraft.Part> draftParts = draft.parts();

        for (int i = 0; i < draftParts.size(); i++) {
            AiPlanDraft.Part part = draftParts.get(i);
            AiPlanDraft.Seeds seeds = part == null ? null : part.seeds();
            LinkedHashSet<String> members = new LinkedHashSet<>();

            if (seeds != null) {
                // ① 关键词走受控追踪（防串味）；②③ 编号 / 单元是精确指定，
                // 若与别的分区撞车，交给闸门 G6 报「重叠」让自审去修，而不是这里静默吞掉
                expandKeywords(graph, source, boundary, publicNodes, claimed, i, seeds, members, unmatchedSeeds);
                expandNodeNos(graph, source, seeds, members, unmatchedSeeds);
                expandUnits(graph, seeds, members, unmatchedSeeds);
            }

            // 登记本区认领：只登记关键词追踪带出来的非公共元件（公共节点各区可作副本共享）
            for (String id : members) {
                if (!publicNodes.isPublic(id) && !claimed.containsKey(id)) {
                    claimed.put(id, i);
                }
            }

            // ④ 空分区丢弃 + 回传
            if (members.isEmpty()) {
                emptyParts.add(part == null ? null : part.key());
                continue;
            }

            // ⑤ edgeIds：一端在 members 的边（与 KEYWORD 口径同源）
            List<String> edgeIds = new ArrayList<>();
            for (SplitEdge edge : source.edges()) {
                if (members.contains(edge.sourceCell()) || members.contains(edge.targetCell())) {
                    edgeIds.add(edge.id());
                }
            }

            String name = part != null && part.name() != null && !part.name().isBlank()
                    ? part.name().trim() : DEFAULT_NAME;
            parts.add(new SplitGroupDraft(KEY_PREFIX + i, name, SplitBasisEnum.AI_PLAN.getText(),
                    new ArrayList<>(members), edgeIds, List.of(), List.of(),
                    boundaryLabelsOf(members, graph, boundary), false, List.of(), List.of()));
        }
        return new ExpandResult(parts, emptyParts, unmatchedSeeds);
    }

    // ------------------------------------------------------------------ 三类种子

    /**
     * ① 关键词种子：复用 {@link KeywordMatcher} 命中 + <b>受控追踪</b>（M4 与 {@code FUNCTION} 同口径）。
     * <p>已被前序分区认领的元件直接跳过（命中了但归别人 → 不记 unmatchedSeeds，因为词本身命中了）。
     */
    private void expandKeywords(SplitGraph graph, SplitGraphSource source, SplitBoundary boundary,
                                SplitPublicNodes publicNodes, Map<String, Integer> claimed, int selfPart,
                                AiPlanDraft.Seeds seeds, LinkedHashSet<String> members,
                                List<String> unmatchedSeeds) {
        for (String keyword : seeds.keywords()) {
            if (keyword == null || keyword.isBlank()) {
                continue;
            }
            LinkedHashSet<String> hits = new LinkedHashSet<>();
            for (String nodeId : graph.nodeIds()) {
                if (boundary.isNonSeedBoundary(nodeId)) {
                    continue;
                }
                if (claimedByOther(claimed, nodeId, selfPart)) {
                    continue;
                }
                if (KeywordMatcher.matchScore(keyword, source.node(nodeId)) > 0) {
                    hits.add(nodeId);
                }
            }
            if (!hits.isEmpty()) {
                members.addAll(traceFrom(hits, graph, publicNodes, claimed, selfPart));
            } else {
                unmatchedSeeds.add("kw:" + keyword);
            }
        }
    }

    /**
     * ② 编号种子：{@code componentNumber}/{@code label}/{@code name} 精确等于命中。
     */
    private void expandNodeNos(SplitGraph graph, SplitGraphSource source, AiPlanDraft.Seeds seeds,
                               LinkedHashSet<String> members, List<String> unmatchedSeeds) {
        for (String no : seeds.nodeNos()) {
            if (no == null || no.isBlank()) {
                continue;
            }
            LinkedHashSet<String> hits = new LinkedHashSet<>();
            for (String nodeId : graph.nodeIds()) {
                SplitNode node = source.node(nodeId);
                if (node != null && (equalsText(node.componentNumber(), no)
                        || equalsText(node.label(), no) || equalsText(node.name(), no))) {
                    hits.add(nodeId);
                }
            }
            if (!hits.isEmpty()) {
                members.addAll(hits);
            } else {
                unmatchedSeeds.add("no:" + no);
            }
        }
    }

    /**
     * ③ 单元种子：{@code U{k}} → {@code circuitUnits().get(k-1)}（1 基，越界判空）。
     */
    private void expandUnits(SplitGraph graph, AiPlanDraft.Seeds seeds, LinkedHashSet<String> members,
                             List<String> unmatchedSeeds) {
        List<Set<String>> units = graph.circuitUnits();
        for (String unitId : seeds.units()) {
            int index = unitIndex(unitId);
            // 越界判空（S10）：U0 / Ux / U999 一律记未命中，不猜测
            if (index >= 1 && index <= units.size()) {
                members.addAll(units.get(index - 1));
            } else {
                unmatchedSeeds.add("unit:" + unitId);
            }
        }
    }

    /**
     * 是否已被<b>别的</b>分区认领（I15：别的区先到先得）。
     */
    private static boolean claimedByOther(Map<String, Integer> claimed, String nodeId, int selfPart) {
        Integer owner = claimed.get(nodeId);
        return owner != null && owner != selfPart;
    }

    /**
     * 单元号 → 下标（1 基）。{@code ^U(\d+)$}，非法/越界返回 0。
     *
     * @param unitId 单元号（如 {@code U12}）
     * @return 下标（1 基）；非法返回 0
     */
    public static int unitIndex(String unitId) {
        if (unitId == null) {
            return 0;
        }
        Matcher matcher = UNIT_ID.matcher(unitId.trim());
        if (!matcher.matches()) {
            return 0;
        }
        try {
            return Integer.parseInt(matcher.group(1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ 追踪 / 标签

    /**
     * 多源 BFS <b>受控追踪</b>（M4，与 {@code FUNCTION} 同口径）：
     * <ul>
     *   <li><b>I14</b> 公共节点（电源 / 搭铁 / 插件端子 / 绞接点 / 保险丝盒）纳入但不再展开 ——
     *       否则各系统沿同一束绞接点互相穿透成一片（真实主图实测四组两两重叠 7~12 个）；</li>
     *   <li><b>I15</b> 已被别的分区认领的节点既不纳入也不穿透。</li>
     * </ul>
     */
    private static LinkedHashSet<String> traceFrom(Collection<String> seeds, SplitGraph graph,
                                                   SplitPublicNodes publicNodes,
                                                   Map<String, Integer> claimed, int selfPart) {
        LinkedHashSet<String> nodeIds = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>(seeds);
        while (!queue.isEmpty()) {
            String nodeId = queue.poll();
            if (!nodeIds.add(nodeId)) {
                continue;
            }
            if (claimedByOther(claimed, nodeId, selfPart)) {
                nodeIds.remove(nodeId);
                continue;
            }
            // I14：公共节点纳入不穿透（含边界三类，覆盖原 I5 口径）
            if (publicNodes.isPublic(nodeId)) {
                continue;
            }
            for (String neighbour : graph.adjacency().getOrDefault(nodeId, Set.of())) {
                if (nodeIds.contains(neighbour) || claimedByOther(claimed, neighbour, selfPart)) {
                    continue;
                }
                queue.add(neighbour);
            }
        }
        return nodeIds;
    }

    /**
     * 分区内追到的边界标签（{@code 电源框 X}/{@code 搭铁 Y}，≤3，保序）。
     */
    private static List<String> boundaryLabelsOf(Collection<String> members, SplitGraph graph,
                                                 SplitBoundary boundary) {
        LinkedHashSet<String> labels = new LinkedHashSet<>();
        SplitGraphSource source = graph.source();
        for (String nodeId : members) {
            for (String neighbour : graph.adjacency().getOrDefault(nodeId, Set.of())) {
                if (labels.size() >= STOP_LABEL_MAX) {
                    return new ArrayList<>(labels);
                }
                switch (boundary.kindOf(neighbour)) {
                    case POWER -> labels.add("电源框 " + displayLabel(source, neighbour));
                    case GROUND -> labels.add("搭铁 " + displayLabel(source, neighbour));
                    default -> {
                        // 非边界，忽略
                    }
                }
            }
        }
        return new ArrayList<>(labels);
    }

    private static String displayLabel(SplitGraphSource source, String nodeId) {
        SplitNode node = source.node(nodeId);
        return node == null ? (nodeId == null ? "" : nodeId) : node.displayLabel();
    }

    private static boolean equalsText(String value, String target) {
        return value != null && value.equals(target);
    }
}
