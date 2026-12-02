package com.forcartech.common.core.split.digest;

import com.fasterxml.jackson.databind.JsonNode;
import com.forcartech.common.core.split.SplitBoundary;
import com.forcartech.common.core.split.SplitGraph;
import com.forcartech.common.core.split.SplitGraphSource;
import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 摘要构建 + 剪枝/分块（服务 §2.1、§5.2、S9，I10）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description <b>纯内存、零 DB、零模型</b>。确定性（I10）：全程 {@code LinkedHashMap}/{@code LinkedHashSet}
 * + 显式排序（单元样本按 size 降序、同 size 保源序）。摘要<b>绝不出现坐标、整图原数组</b>；
 * 超 {@code digest-max-nodes} → {@code blocks} 出现、{@code components/units} 降为样本、
 * {@code limits.truncated=true}。
 */
@Component
public final class SplitDigestBuilder {

    /** 单元内元件样本上限（固定小值，只读展示用；工程样本预算见 limits） */
    private static final int UNIT_SAMPLE_COMPONENTS_MAX = 5;
    /** 摘要口径提示条数上限 */
    private static final int MAX_REASONS = 3;

    /**
     * 构建语义摘要。
     *
     * @param graph  中立图（L0）
     * @param limits 工程预算快照（{@code truncated} 由本方法回填）
     * @return 摘要（可序列化为 JSON）
     */
    public SplitDigest build(SplitGraph graph, SplitDigestLimits limits) {
        SplitGraphSource source = graph.source();
        SplitBoundary boundary = graph.boundary();
        SplitDigestLimits cfg = limits == null
                ? new SplitDigestLimits(0, SplitDigestLimitsResolver.SOURCE_DEFAULT, 20, 5, 20, 400, false)
                : limits;

        // —— 元件：剔除容器盒、电源节点/电源框（保 source.nodes() 源序）——
        Map<String, String> harnessIndex = nodeHarnessIndex(graph);
        List<SplitDigestComponent> comps = componentsOf(graph, harnessIndex);
        List<Set<String>> rawUnits = graph.circuitUnits();

        boolean needBlocks = comps.size() > cfg.digestMaxNodes();
        boolean truncated = needBlocks;

        // —— 电源 / 供电束（唯一真源 SplitPowerIndex）——
        List<SplitDigestPower> powers = powersOf(graph);
        List<SplitDigestFeed> feeds = feedsOf(graph);

        SplitDigestStats stats = new SplitDigestStats(comps.size(), source.edges().size(), rawUnits.size(),
                distinctHarnessCount(source), distinctModuleCodes(comps), powers.size(), countGrounds(graph, boundary));

        // —— 组件：不超限全量；超限只放样本 ——
        List<SplitDigestComponent> componentSamples = needBlocks
                ? firstN(comps, cfg.sampleComponents()) : comps;

        // —— 单元：不超限全量；超限只放样本（按 size 降序后取前 N，同 size 保源序）——
        List<SplitDigestUnit> allUnits = unitsOf(graph, cfg);
        List<SplitDigestUnit> unitSamples = needBlocks
                ? firstN(sortBySizeDescThenIndex(allUnits), cfg.sampleUnits()) : allUnits;

        // —— 分块（超限才做）：先 harness、再 moduleCode ——
        List<SplitDigestBlock> blocks = needBlocks ? blocksOf(comps, cfg.blockSize()) : List.of();

        List<String> reasons = reasonsOf(powers, feeds, distinctHarnessCount(source));
        SplitDigestLimits snapshot = cfg.withTruncated(truncated);
        return new SplitDigest(stats, componentSamples, unitSamples, powers, feeds, blocks,
                snapshot.toParams(), reasons);
    }

    // ------------------------------------------------------------------ 元件

    /**
     * 元件摘要项（保 {@code source.nodes()} 源序；剔除容器盒、电源图元）。
     *
     * <p>元件所属线束：优先节点 {@code data.harnessId}；缺失时退回「首条带 {@code data.harnessId}
     * 的相邻边」的线束（真实主图线束记在边上）。
     */
    private List<SplitDigestComponent> componentsOf(SplitGraph graph, Map<String, String> harnessIndex) {
        List<SplitDigestComponent> comps = new ArrayList<>();
        for (SplitNode node : graph.source().nodes()) {
            if (node.id() == null || node.id().isBlank()) {
                continue;
            }
            if (graph.containerIndex().isContainer(node.id()) || graph.powerIndex().isPower(node.id())) {
                continue;
            }
            String prefix = prefixOf(node);
            String moduleCode = dataText(node, "moduleCode");
            if (moduleCode == null || moduleCode.isBlank()) {
                moduleCode = prefix;
            }
            String harnessId = dataText(node, "harnessId");
            if (harnessId == null || harnessId.isBlank()) {
                harnessId = harnessIndex.get(node.id());
            }
            String no = node.componentNumber() != null && !node.componentNumber().isBlank()
                    ? node.componentNumber() : node.id();
            String type = node.dataType() != null && !node.dataType().isBlank()
                    ? node.dataType() : node.normalizedShape();
            comps.add(new SplitDigestComponent(no, node.name(), type, harnessId, moduleCode, prefix));
        }
        return comps;
    }

    /**
     * 节点 → 所属手画线束（首条带 {@code data.harnessId} 的相邻边），保源序。
     */
    private Map<String, String> nodeHarnessIndex(SplitGraph graph) {
        LinkedHashMap<String, String> index = new LinkedHashMap<>();
        for (SplitEdge edge : graph.source().edges()) {
            String harnessId = edge.harnessId();
            if (harnessId == null || harnessId.isBlank()) {
                continue;
            }
            if (edge.sourceCell() != null) {
                index.putIfAbsent(edge.sourceCell(), harnessId);
            }
            if (edge.targetCell() != null) {
                index.putIfAbsent(edge.targetCell(), harnessId);
            }
        }
        return index;
    }

    // ------------------------------------------------------------------ 单元

    /**
     * 回路单元摘要项（编号 {@code U1..Un} 严格按 {@code circuitUnits()} 下标）。
     */
    private List<SplitDigestUnit> unitsOf(SplitGraph graph, SplitDigestLimits limits) {
        List<Set<String>> units = graph.circuitUnits();
        SplitGraphSource source = graph.source();
        List<SplitDigestUnit> result = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            Set<String> unit = units.get(i);
            String powerLabel = null;
            String groundLabel = null;
            for (String nodeId : unit) {
                for (String neighbour : graph.adjacency().getOrDefault(nodeId, Set.of())) {
                    SplitBoundary.BoundaryKind kind = graph.boundary().kindOf(neighbour);
                    if (kind == SplitBoundary.BoundaryKind.POWER && powerLabel == null) {
                        powerLabel = "电源框 " + displayLabel(source, neighbour);
                    } else if (kind == SplitBoundary.BoundaryKind.GROUND && groundLabel == null) {
                        groundLabel = "搭铁 " + displayLabel(source, neighbour);
                    }
                }
                if (powerLabel != null && groundLabel != null) {
                    break;
                }
            }
            result.add(new SplitDigestUnit("U" + (i + 1), unit.size(), powerLabel, groundLabel,
                    wireSamplesOf(graph, unit, limits.sampleWires()),
                    sampleComponentsOf(source, unit)));
        }
        return result;
    }

    /**
     * 单元线号样本（一端在单元内即算；跳过空号；保源序；≤ max）。
     */
    private List<String> wireSamplesOf(SplitGraph graph, Set<String> unit, int max) {
        List<String> samples = new ArrayList<>();
        for (SplitEdge edge : graph.source().edges()) {
            if (samples.size() >= max) {
                break;
            }
            if (!unit.contains(edge.sourceCell()) && !unit.contains(edge.targetCell())) {
                continue;
            }
            String wireNumber = wireNumberOf(edge);
            if (wireNumber != null && !wireNumber.isBlank()) {
                samples.add(wireNumber);
            }
        }
        return samples;
    }

    /**
     * 单元内元件样本（保源序，≤ {@value #UNIT_SAMPLE_COMPONENTS_MAX}）。
     */
    private List<String> sampleComponentsOf(SplitGraphSource source, Set<String> unit) {
        List<String> samples = new ArrayList<>();
        for (String nodeId : unit) {
            if (samples.size() >= UNIT_SAMPLE_COMPONENTS_MAX) {
                break;
            }
            samples.add(displayLabel(source, nodeId));
        }
        return samples;
    }

    // ------------------------------------------------------------------ 电源 / 供电束

    /**
     * 电源摘要项（电源节点在前、电源框在后；保 {@code SplitPowerIndex} 序）。
     */
    private List<SplitDigestPower> powersOf(SplitGraph graph) {
        List<SplitDigestPower> result = new ArrayList<>();
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        ids.addAll(graph.powerIndex().powerNodeIds());
        ids.addAll(graph.powerIndex().powerBoxIds());
        SplitGraphSource source = graph.source();
        for (String id : ids) {
            SplitNode node = source.node(id);
            String shape = node == null ? null : node.normalizedShape();
            List<SplitDigestPower.Rail> rails = new ArrayList<>();
            for (SplitGraphSourcePowerRail rail : railsOf(graph, id)) {
                rails.add(new SplitDigestPower.Rail(rail.row(), rail.label(), rail.ports(), rail.wires()));
            }
            result.add(new SplitDigestPower(id, shape, rails));
        }
        return result;
    }

    /**
     * 供电束摘要项（委托 {@code SplitPowerIndex.feeds()}）。
     */
    private List<SplitDigestFeed> feedsOf(SplitGraph graph) {
        List<SplitDigestFeed> result = new ArrayList<>();
        for (com.forcartech.common.core.split.SplitPowerIndex.Feed feed : graph.powerIndex().feeds()) {
            List<SplitDigestPower.Rail> rows = new ArrayList<>();
            List<String> rails = feed.rails();
            for (int i = 0; i < rails.size(); i++) {
                rows.add(new SplitDigestPower.Rail(i + 1, rails.get(i), List.of(), 0));
            }
            result.add(new SplitDigestFeed(feed.harnessId(), rows));
        }
        return result;
    }

    /**
     * 取电源节点供电轨（适配层，避免直接依赖 {@code SplitPowerIndex.Rail} 于对外 record）。
     */
    private List<SplitGraphSourcePowerRail> railsOf(SplitGraph graph, String powerNodeId) {
        List<SplitGraphSourcePowerRail> rails = new ArrayList<>();
        for (com.forcartech.common.core.split.SplitPowerIndex.Rail rail : graph.powerIndex().railsOf(powerNodeId)) {
            rails.add(new SplitGraphSourcePowerRail(rail.row(), rail.label(), rail.ports(), rail.wires()));
        }
        return rails;
    }

    /**
     * 供电轨中转（内部用）。
     */
    private record SplitGraphSourcePowerRail(int row, String label, List<String> ports, int wires) {
    }

    // ------------------------------------------------------------------ 分块

    /**
     * 一级按 {@code harnessId} 分块；块内仍超 {@code blockSize} 再按 {@code moduleCode} 二级分块。
     */
    private List<SplitDigestBlock> blocksOf(List<SplitDigestComponent> comps, int blockSize) {
        LinkedHashMap<String, List<SplitDigestComponent>> byHarness = new LinkedHashMap<>();
        for (SplitDigestComponent comp : comps) {
            byHarness.computeIfAbsent(comp.harnessId() == null ? "" : comp.harnessId(),
                    k -> new ArrayList<>()).add(comp);
        }
        List<SplitDigestBlock> blocks = new ArrayList<>();
        for (Map.Entry<String, List<SplitDigestComponent>> entry : byHarness.entrySet()) {
            List<SplitDigestComponent> members = entry.getValue();
            if (members.size() > blockSize) {
                LinkedHashMap<String, Integer> byModule = new LinkedHashMap<>();
                for (SplitDigestComponent comp : members) {
                    String moduleCode = comp.moduleCode() == null ? "" : comp.moduleCode();
                    byModule.merge(moduleCode, 1, Integer::sum);
                }
                for (Map.Entry<String, Integer> module : byModule.entrySet()) {
                    blocks.add(new SplitDigestBlock("moduleCode:" + module.getKey(), "module", module.getValue()));
                }
            } else {
                blocks.add(new SplitDigestBlock("harnessGroup:" + entry.getKey(), "harness", members.size()));
            }
        }
        return blocks;
    }

    // ------------------------------------------------------------------ 统计 / 提示

    /**
     * 手画线束分组数（边 {@code data.harnessId} 去重、保序）。
     */
    private int distinctHarnessCount(SplitGraphSource source) {
        LinkedHashSet<String> harnesses = new LinkedHashSet<>();
        for (SplitEdge edge : source.edges()) {
            if (edge.harnessId() != null && !edge.harnessId().isBlank()) {
                harnesses.add(edge.harnessId());
            }
        }
        return harnesses.size();
    }

    /**
     * 模块码数（元件 {@code moduleCode} 去重、保序）。
     */
    private int distinctModuleCodes(List<SplitDigestComponent> comps) {
        LinkedHashSet<String> codes = new LinkedHashSet<>();
        for (SplitDigestComponent comp : comps) {
            if (comp.moduleCode() != null && !comp.moduleCode().isBlank()) {
                codes.add(comp.moduleCode());
            }
        }
        return codes.size();
    }

    /**
     * 搭铁数（边界判定唯一真源 {@code SplitBoundary}）。
     */
    private int countGrounds(SplitGraph graph, SplitBoundary boundary) {
        int count = 0;
        for (String nodeId : graph.nodeIds()) {
            if (boundary.kindOf(nodeId) == SplitBoundary.BoundaryKind.GROUND) {
                count++;
            }
        }
        return count;
    }

    /**
     * 口径提示（缺电源/缺线束），≤ {@value #MAX_REASONS} 条，保序。
     */
    private List<String> reasonsOf(List<SplitDigestPower> powers, List<SplitDigestFeed> feeds, int harnessCount) {
        List<String> reasons = new ArrayList<>();
        if (powers.isEmpty() && feeds.isEmpty()) {
            reasons.add("父图无电源节点，退到按模块码/前缀分组");
        }
        if (harnessCount == 0) {
            reasons.add("父图无手画线束分组");
        }
        return reasons.size() > MAX_REASONS ? new ArrayList<>(reasons.subList(0, MAX_REASONS)) : reasons;
    }

    // ------------------------------------------------------------------ 工具

    private static <T> List<T> firstN(List<T> list, int n) {
        if (n <= 0) {
            return new ArrayList<>();
        }
        return list.size() <= n ? new ArrayList<>(list) : new ArrayList<>(list.subList(0, n));
    }

    /**
     * 单元按 size 降序（同 size 保源序，依赖稳定排序）。
     */
    private static List<SplitDigestUnit> sortBySizeDescThenIndex(List<SplitDigestUnit> units) {
        List<SplitDigestUnit> sorted = new ArrayList<>(units);
        sorted.sort(Comparator.comparingInt(SplitDigestUnit::size).reversed());
        return sorted;
    }

    private static String displayLabel(SplitGraphSource source, String nodeId) {
        SplitNode node = source.node(nodeId);
        return node == null ? (nodeId == null ? "" : nodeId) : node.displayLabel();
    }

    /**
     * 元件编号前缀：连续字母（如 {@code D8040 → D}）。
     */
    private static String prefixOf(SplitNode node) {
        String text = node.componentNumber();
        if (text == null || text.isBlank()) {
            text = node.label();
        }
        if (text == null || text.isEmpty()) {
            return null;
        }
        int i = 0;
        while (i < text.length() && Character.isLetter(text.charAt(i))) {
            i++;
        }
        return i == 0 ? null : text.substring(0, i).toUpperCase(java.util.Locale.ROOT);
    }

    /**
     * 读节点 {@code data.<field>} 文本。
     */
    private static String dataText(SplitNode node, String field) {
        JsonNode raw = node.raw();
        JsonNode data = raw == null ? null : raw.get("data");
        if (data == null || !data.isObject()) {
            return null;
        }
        JsonNode value = data.get(field);
        return value != null && value.isValueNode() ? value.asText() : null;
    }

    /**
     * 线号（<b>逐字镜像</b> {@code CircuitGraphCutter.wireNumberOf}）。
     *
     * <p>该方法在 {@code com.forcartech.common.core.split} 是包内共享（package-private），
     * 本类在不同包且 {@code CircuitGraphCutter} 属冻结的 M2 代码（零 arity 变更），
     * 故此处镜像同一口径：{@code data.wireNumber} → {@code labels[0].attrs.label.text}。
     */
    private static String wireNumberOf(SplitEdge edge) {
        if (edge == null) {
            return null;
        }
        JsonNode raw = edge.raw();
        JsonNode data = raw == null ? null : raw.get("data");
        if (data != null && data.isObject()) {
            JsonNode wireNumber = data.get("wireNumber");
            if (wireNumber != null && wireNumber.isValueNode()) {
                return wireNumber.asText();
            }
        }
        JsonNode labels = edge.labelsRaw() != null ? edge.labelsRaw() : (raw == null ? null : raw.get("labels"));
        if (labels != null && labels.isArray() && !labels.isEmpty()) {
            JsonNode text = labels.get(0).path("attrs").path("label").path("text");
            if (text.isValueNode()) {
                return text.asText();
            }
        }
        return null;
    }
}
