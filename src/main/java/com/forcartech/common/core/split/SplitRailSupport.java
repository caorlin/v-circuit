package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitNode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 拆分中立模型 · 轨支撑（L0/L1，服务 R1/R2；{@code PowerRailPlanner} 与 {@code ContainerPlanner} 共用）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 两件事，<b>零 DB</b>（只吃中立模型）：
 * <ol>
 *   <li><b>轨接入点判定</b>（R1）：两支来源产出同一种 {@link RailAttach}——
 *       支 1「电源节点端口行号」（端口 {@code ^[LR](\d+)$} → 行 → {@code railsOf()} 的 label，空退 {@code 第i行}）；
 *       支 2「供电束锚点挂接」（锚点边端点 {@code cell} == 束内某条边 id → 该边在 {@code edgeIds()} 里的序号 +1 即行号
 *       → {@code feed.rails()[序号]}，空退 {@code 第i行}）。</li>
 *   <li><b>轨前缀聚合</b>（R2）：从「本次实际出现的 label」提取字母前缀，<b>不预置关键词表</b>；
 *       <b>F1</b> 拉平大小写（{@code ig1}/{@code IG1} 合一）；不匹配模式的 label
 *       （{@code BATT}/{@code 30}/{@code IG}/{@code 第6行}/{@code 30BATT}/{@code IG1A}）单独成轨。</li>
 * </ol>
 * 确定性（I10）：全程 {@code LinkedHashMap}/{@code LinkedHashSet} + 显式排序。
 */
public final class SplitRailSupport {

    /** 供电轨端口 id 正则（复用 {@code SplitPowerIndex} 口径）：第 i 行 */
    private static final Pattern RAIL_PORT = Pattern.compile("^[LR](\\d+)$");

    /**
     * 规则①：尾部整个数字段（前缀 = 去掉尾部数字段），如 {@code IG1 → IG}、{@code IG12 → IG}、{@code A30 → A}。
     *
     * <p>用惰性 {@code (.*?)} 抓「紧邻结尾数字段之前」的部分：前缀恒以非数字结尾
     * （若前缀末位仍是数字，说明它还在尾部数字段里，{@code \d+} 会把它一起吞掉）；
     * 纯数字（如 {@code 30}）前缀为空 → 交由调用方判 {@code null} 单独成轨。
     * <b>绝不能</b>写成贪婪 {@code ^(.*)(\d+)$}（会把 {@code 30} 误剥成 {@code 3}）。
     */
    private static final Pattern TRAILING_DIGITS = Pattern.compile("^(.*?)([0-9]+)$");

    /**
     * 规则②：数字打头 + 尾部单个 ASCII 字母（前缀 = 前半数字段），如 {@code 30A → 30}、{@code 30B → 30}。
     *
     * <p>尾部<b>仅一个</b>字母：{@code 30BATT}（尾 4 字母）、{@code IG1A}（非数字打头）一律不匹配 → 单独成轨。
     */
    private static final Pattern DIGITS_THEN_LETTER = Pattern.compile("^([0-9]+)([A-Za-z])$");

    private SplitRailSupport() {
    }

    /**
     * 轨接入点来源种类。
     */
    public enum SourceKind {
        /** 电源节点（{@code circuit-power}）端口行号 */
        POWER_NODE,
        /** 供电束（手画线束形态的虚拟电源）锚点挂接 */
        POWER_FEED
    }

    /**
     * 轨接入点（两类来源产出同一种结构，后续投票/聚合只认它）。
     *
     * @param sourceKind 来源种类（{@link SourceKind} 的 name）
     * @param sourceId   来源 id：电源节点支 = 电源节点 id；供电束支 = {@code harnessId}
     * @param row        行号（电源节点支 = 端口数字；供电束支 = 束内边序号 +1）
     * @param label      轨标签（电源节点支 = {@code railsOf().label()}；供电束支 = {@code feed.rails()[序号]}；
     *                   空退 {@code 第i行}）
     * @param portId     电源节点支的端口 id（供电束支为 null）
     * @param edgeId     产生该接入点的边 id
     * @param loadNodeId 负载端节点 id（接入点归属「负载端所在单元」）
     */
    public record RailAttach(String sourceKind, String sourceId, int row, String label,
                             String portId, String edgeId, String loadNodeId) {
    }

    /**
     * 由 {@link SplitGraph} 产出全部轨接入点（保序确定）。
     *
     * <p>判定只看端点 {@code cell}（+ 电源节点端口正则），<b>与端口语义无关</b>（用哪一行供电属渲染层）；
     * 浮空端点（{@code cell==null}）自动跳过（I8）。
     *
     * @param graph 中立图
     * @return 轨接入点列表；保序：先电源节点支（节点序 → 边序），后供电束支（束序 → 边序）
     */
    public static List<RailAttach> railAttachments(SplitGraph graph) {
        List<RailAttach> result = new ArrayList<>();
        if (graph == null) {
            return result;
        }
        SplitPowerIndex power = graph.powerIndex();
        SplitGraphSource source = graph.source();
        Set<String> nodeIds = source.nodeMap().keySet();

        // ── 支 1：电源节点端口行号（R1 电源节点支 / I13）─────────────────────
        for (String pid : power.powerNodeIds()) {
            Map<Integer, String> labelByRow = new LinkedHashMap<>();
            for (SplitPowerIndex.Rail rail : power.railsOf(pid)) {
                labelByRow.put(rail.row(), rail.label());
            }
            for (SplitEdge edge : source.edges()) {
                for (End end : endsOf(edge)) {
                    if (!end.cell().equals(pid)) {
                        continue;
                    }
                    Matcher matcher = RAIL_PORT.matcher(end.port() == null ? "" : end.port());
                    if (!matcher.matches()) {
                        continue;
                    }
                    int row = Integer.parseInt(matcher.group(1));
                    String label = labelByRow.getOrDefault(row, "第" + row + "行");
                    if (end.other() != null && nodeIds.contains(end.other())) {
                        result.add(new RailAttach(SourceKind.POWER_NODE.name(), pid, row, label,
                                end.port(), edge.id(), end.other()));
                    }
                }
            }
        }

        // ── 支 2：供电束锚点挂接（R1 供电束支 / I13）────────────────────────
        for (SplitPowerIndex.Feed feed : power.feeds()) {
            for (SplitEdge edge : source.edges()) {
                for (End end : endsOf(edge)) {
                    // 锚点挂接：端点是束内某条边 id（绝不能用 cell 去和「节点集合」比）
                    if (!feed.edgeIds().contains(end.cell())) {
                        continue;
                    }
                    int row = feed.edgeIds().indexOf(end.cell()) + 1;
                    String raw = row <= feed.rails().size() ? feed.rails().get(row - 1) : null;
                    String label = (raw != null && !raw.isBlank()) ? raw : ("第" + row + "行");
                    if (end.other() != null && nodeIds.contains(end.other())) {
                        result.add(new RailAttach(SourceKind.POWER_FEED.name(), feed.harnessId(), row, label,
                                null, edge.id(), end.other()));
                    }
                }
            }
        }
        return result;
    }

    /**
     * 从 label 提取轨前缀（R2，<b>不预置关键词表</b>）。
     *
     * <p><b>F1 收紧 + 拉平大小写</b>（用户裁决 2026-09-24）：先 {@code trim + toUpperCase(Locale.ROOT)}
     * 再套两条规则，从而 {@code ig1} 与 {@code IG1} 合进同一轨 {@code rail:IG}：
     * <ol>
     *   <li>规则① 尾部整个数字段：{@code IG1 → IG}、{@code IG12 → IG}、{@code A30 → A}（{@code ^(.*?)(\d+)$}）；</li>
     *   <li>规则② 数字打头 + 尾部单个 ASCII 字母：{@code 30A → 30}（{@code ^(\d+)([A-Za-z])$}）；</li>
     *   <li>其余（纯数字 {@code 30}、纯字母 {@code IG}/{@code BATT}、末字非 ASCII 字母的 {@code 第6行}、
     *       过并的 {@code 30BATT}、{@code IG1A}）→ 返回 {@code null}，调用方令其单独成轨。</li>
     * </ol>
     * <p>注意：返回的前缀是<b>大写</b>后的结果；组内 labels 展示仍保留原文（见
     * {@link #groupRailLabels(Collection)}），组名要诚实展示实际出现的 label。
     *
     * @param label 轨 label
     * @return 大写前缀；不匹配 / 空返回 {@code null}
     */
    public static String prefixOf(String label) {
        if (label == null || label.isBlank()) {
            return null;
        }
        // F1：拉平大小写（ig1 -> IG1 -> IG），只影响前缀计算，不影响 labels 原文展示
        String s = label.trim().toUpperCase(Locale.ROOT);
        Matcher digits = TRAILING_DIGITS.matcher(s);
        if (digits.matches()) {
            String prefix = digits.group(1);
            // 纯数字（30）前缀为空 → 单独成轨
            return prefix.isEmpty() ? null : prefix;
        }
        Matcher digitsThenLetter = DIGITS_THEN_LETTER.matcher(s);
        if (digitsThenLetter.matches()) {
            return digitsThenLetter.group(1);
        }
        return null;
    }

    /**
     * 轨前缀聚合（R2）：只对「本次实际出现的 labels」按前缀分组。
     *
     * <p>前缀相同的 label 合成一轨（{@code 30A/30B/30C → 30}、{@code IG1/IG2/IG3 → IG}）；
     * 不匹配模式的 label（前缀 = 自身）单独成轨。
     * <p>确定性：组内 labels 升序、组间按 key 升序。
     *
     * @param presentLabels 本次实际出现的 labels（调用方给确定序）
     * @return {@code 前缀 -> labels（升序）}，按 key 升序排列
     */
    public static LinkedHashMap<String, List<String>> groupRailLabels(Collection<String> presentLabels) {
        LinkedHashMap<String, List<String>> groups = new LinkedHashMap<>();
        if (presentLabels == null) {
            return groups;
        }
        for (String label : presentLabels) {
            String prefix = prefixOf(label);
            String key = prefix != null ? prefix : label;
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(label);
        }
        LinkedHashMap<String, List<String>> sorted = new LinkedHashMap<>();
        List<String> keys = new ArrayList<>(groups.keySet());
        keys.sort(String::compareTo);
        for (String key : keys) {
            List<String> labels = groups.get(key);
            labels.sort(String::compareTo);
            sorted.put(key, labels);
        }
        return sorted;
    }

    /**
     * 取 label 对应的「轨 key 前缀」：能提前缀用前缀，否则用 label 自身（单独成轨）。
     */
    public static String prefixKeyOf(String label) {
        String prefix = prefixOf(label);
        return prefix != null ? prefix : label;
    }

    /**
     * 一支轨组的默认组名（R3，<b>不写死中文映射</b>）：
     * 前缀命中 → {@code <前缀> 路（<label1>/<label2>…）}（单 label 亦含括号）；不匹配 → label 原样。
     */
    public static String railGroupName(String prefix, List<String> labels) {
        if (labels == null || labels.isEmpty()) {
            return prefix;
        }
        if (labels.size() == 1 && labels.get(0).equals(prefix)) {
            return prefix;
        }
        return prefix + " 路（" + String.join("/", labels) + "）";
    }

    /**
     * 边两端（仅含 {@code cell != null} 的两端）。
     *
     * <p>返回 {@code [(sourceCell, sourcePort, targetCell), (targetCell, targetPort, sourceCell)]}；
     * 浮空端点（坐标，{@code cell==null}）自动跳过 —— I8 的「浮空端点不参与」。
     */
    private static List<End> endsOf(SplitEdge edge) {
        List<End> ends = new ArrayList<>(2);
        if (edge.sourceCell() != null) {
            ends.add(new End(edge.sourceCell(), edge.sourcePort(), edge.targetCell()));
        }
        if (edge.targetCell() != null) {
            ends.add(new End(edge.targetCell(), edge.targetPort(), edge.sourceCell()));
        }
        return ends;
    }

    /**
     * 边的一端。
     *
     * @param cell  本端 cell
     * @param port  本端端口（可为 null）
     * @param other 对端 cell（可为 null）
     */
    private record End(String cell, String port, String other) {
    }

    /**
     * 便捷：轨组 labels（去重保序）——供 Planner 收集「组内前端可见标签」。
     */
    public static List<String> distinctLabels(Collection<String> labels) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (labels != null) {
            for (String label : labels) {
                if (label != null) {
                    set.add(label);
                }
            }
        }
        return new ArrayList<>(set);
    }

    /**
     * 便捷：节点集合的展示名（{@code componentNumber → name → label → id}）。
     */
    static String displayLabel(SplitGraphSource source, String nodeId) {
        SplitNode node = source == null ? null : source.node(nodeId);
        return node == null ? (nodeId == null ? "" : nodeId) : node.displayLabel();
    }
}
