package com.forcartech.common.core.split;

import com.fasterxml.jackson.databind.JsonNode;
import com.forcartech.common.core.layout.engine.LayoutConstants;
import com.forcartech.common.core.split.model.SplitEdge;
import com.forcartech.common.core.split.model.SplitNode;
import com.forcartech.common.core.split.model.SplitPort;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 拆分中立模型 · 电源判定唯一真源 + 供电轨表（L0，服务 I2、I6、I13）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 所有「是不是电源」的判定只允许调本类，禁止裸字符串比较（否则存量
 * {@code circuit-harness} 识别不出 → 回路单元被切碎）。三种输入形态的判定顺序：
 * <ol>
 *   <li>归一化 shape == {@code circuit-power}（含旧名 {@code circuit-harness}）→ <b>电源节点</b>；</li>
 *   <li>归一化 shape == {@code circuit-power-box}（样式桶直接是电源框）→ <b>电源框</b>；</li>
 *   <li>归一化 shape == {@code circuit-component} 且（{@code data.type} 含 power/电源、
 *       或名称命中 {@link LayoutConstants#isPowerKeyword}、或样式桶键为 {@code circuit-power-box}）
 *       → <b>电源框</b>；</li>
 *   <li>一组 {@code data.harnessId} 相同、且<b>每根两端都是坐标</b>的平行边 → <b>供电束（虚拟电源）</b>。
 *       真实主图里给整车供电的那一束 30A/30B/30C/IG1/IG2/IG3 就是这种画法：它不是节点，
 *       下游靠「端点指向另一条边 + {@code harnessAttachRatio} 锚点」挂上去。
 *       前三条只覆盖节点，这一条覆盖<b>边形态的电源</b>，见 {@link Feed}。</li>
 * </ol>
 * 供电轨（I13）：电源节点端口 id 形如 {@code L1/R4}，第 i 行对应 {@code data.labels[i-1]}，
 * 标签空则退回 {@code 第i行}（不建关键词表、不做名称猜测）。
 */
public final class SplitPowerIndex {

    /** 供电轨端口 id 正则：第 i 行 */
    private static final Pattern RAIL_PORT = Pattern.compile("^[LR](\\d+)$");

    /** 电源框样式桶键名候选（cells 形态可能写在 data 下） */
    private static final List<String> STYLE_KEY_FIELDS =
            List.of("styleKey", "shapeKey", "shapeBucket", "style", "bucket");

    /** 电源框样式桶取值 */
    private static final String POWER_BOX_BUCKET = "circuit-power-box";

    /**
     * 供电轨（一行 = 一个电源端口行）。
     *
     * @param row   行号（端口 id 里的数字）
     * @param label 线号（{@code data.labels[row-1]}，为空退回 {@code 第<row>行}）
     * @param ports 该行上的端口 id 列表
     * @param wires 接入该行端口的导线条数
     */
    public record Rail(int row, String label, List<String> ports, int wires) {
    }

    /**
     * 供电束（手画线束形态的<b>虚拟电源</b>，第四条判定）。
     *
     * @param harnessId 线束分组 id（{@code data.harnessId}）
     * @param edgeIds   束内边 id（按行号 y 升序，保序确定）
     * @param rails     束内各行的线号（{@code data.wireNumber}，取不到时为空串占位）
     */
    public record Feed(String harnessId, List<String> edgeIds, List<String> rails) {
    }

    /** 电源种类 */
    private enum Kind { POWER_NODE, POWER_BOX, NONE }

    private final SplitGraph graph;
    private final LinkedHashSet<String> powerNodeIds = new LinkedHashSet<>();
    private final LinkedHashSet<String> powerBoxIds = new LinkedHashSet<>();
    private final LinkedHashMap<String, Feed> feeds = new LinkedHashMap<>();

    private SplitPowerIndex(SplitGraph graph) {
        this.graph = graph;
    }

    /**
     * 在图上构建电源索引。
     */
    public static SplitPowerIndex of(SplitGraph graph) {
        SplitPowerIndex index = new SplitPowerIndex(graph);
        index.build();
        return index;
    }

    private void build() {
        for (SplitNode node : graph.source().nodes()) {
            if (node.id() == null) {
                continue;
            }
            switch (kindOf(node)) {
                case POWER_NODE -> powerNodeIds.add(node.id());
                case POWER_BOX -> powerBoxIds.add(node.id());
                case NONE -> {
                    // 非电源
                }
            }
        }
        buildFeeds();
    }

    /**
     * 第四条判定：手画线束 = 虚拟电源。
     *
     * <p><b>判据是结构性的，不依赖线号关键词表</b>：一组 {@code data.harnessId} 相同的边，
     * 若<b>每根的两端都是坐标</b>（不接任何元件），它就不是导线而是「进线束」——
     * 业务口径上那一束 30A/30B/IG1… 整体就是电源（2026-09-23 定），因此整束登记为供电束。
     * 只要有一根接了节点，就说明这组是普通走线，不登记。
     */
    private void buildFeeds() {
        LinkedHashMap<String, List<SplitEdge>> byGroup = new LinkedHashMap<>();
        for (SplitEdge edge : graph.source().edges()) {
            if (!edge.harness() || edge.harnessId() == null || edge.harnessId().isBlank()) {
                continue;
            }
            byGroup.computeIfAbsent(edge.harnessId(), k -> new ArrayList<>()).add(edge);
        }
        for (Map.Entry<String, List<SplitEdge>> entry : byGroup.entrySet()) {
            List<SplitEdge> group = entry.getValue();
            boolean allFloating = true;
            for (SplitEdge edge : group) {
                if (!edge.floating()) {
                    allFloating = false;
                    break;
                }
            }
            if (!allFloating) {
                continue;
            }
            // 行序按 y 升序（同一束的行距固定）；无坐标时退回源顺序，保证确定性
            List<SplitEdge> ordered = new ArrayList<>(group);
            ordered.sort((a, b) -> Double.compare(rowY(a), rowY(b)));
            List<String> edgeIds = new ArrayList<>();
            List<String> rails = new ArrayList<>();
            for (SplitEdge edge : ordered) {
                edgeIds.add(edge.id());
                rails.add(edge.wireNumber() == null ? "" : edge.wireNumber());
            }
            feeds.put(entry.getKey(), new Feed(entry.getKey(), edgeIds, rails));
        }
    }

    /**
     * 束内某根线的行位置（source 端点 y；取不到退回 target，再取不到记 0 保持相对顺序）。
     */
    private static double rowY(SplitEdge edge) {
        Double y = endpointY(edge.sourceRaw());
        return y == null ? orZero(endpointY(edge.targetRaw())) : y;
    }

    private static Double endpointY(JsonNode endpoint) {
        if (endpoint == null || !endpoint.isObject()) {
            return null;
        }
        JsonNode y = endpoint.get("y");
        return y != null && y.isNumber() ? y.asDouble() : null;
    }

    private static double orZero(Double value) {
        return value == null ? 0D : value;
    }

    /**
     * 是否供电束的边（虚拟电源的载体）。
     */
    public boolean isPowerFeedEdge(String edgeId) {
        if (edgeId == null) {
            return false;
        }
        for (Feed feed : feeds.values()) {
            if (feed.edgeIds().contains(edgeId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 全部供电束边 id（按束顺序 + 束内行序，保序确定）。
     */
    public Set<String> powerFeedEdgeIds() {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (Feed feed : feeds.values()) {
            ids.addAll(feed.edgeIds());
        }
        return ids;
    }

    /**
     * 供电束列表（按分组出现顺序）。
     */
    public List<Feed> feeds() {
        return new ArrayList<>(feeds.values());
    }

    /**
     * 是否存在供电束（父图没有电源图元时，它就是唯一的电源入口）。
     */
    public boolean hasPowerFeed() {
        return !feeds.isEmpty();
    }

    /**
     * 电源判定（shape 优先、data 兜底）。
     */
    private Kind kindOf(SplitNode node) {
        String shape = node.normalizedShape();
        if (LayoutConstants.SHAPE_POWER.equals(shape)) {
            return Kind.POWER_NODE;
        }
        if (POWER_BOX_BUCKET.equals(shape)) {
            return Kind.POWER_BOX;
        }
        if (LayoutConstants.SHAPE_COMPONENT.equals(shape) && isPowerBox(node)) {
            return Kind.POWER_BOX;
        }
        return Kind.NONE;
    }

    /**
     * 电源框兜底：{@code data.type} 含 power/电源、名称命中电源关键词、样式桶键为电源框。
     */
    private boolean isPowerBox(SplitNode node) {
        if (containsAny(node.dataType(), "power", "电源")) {
            return true;
        }
        if (LayoutConstants.isPowerKeyword(node.label()) || LayoutConstants.isPowerKeyword(node.name())) {
            return true;
        }
        JsonNode data = node.raw() == null ? null : node.raw().get("data");
        if (data != null && data.isObject()) {
            for (String field : STYLE_KEY_FIELDS) {
                JsonNode value = data.get(field);
                if (value != null && value.isValueNode() && POWER_BOX_BUCKET.equals(value.asText())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 是否电源（电源节点 + 电源框，两类图元都算）。
     */
    public boolean isPower(String nodeId) {
        return nodeId != null && (powerNodeIds.contains(nodeId) || powerBoxIds.contains(nodeId));
    }

    /**
     * 是否电源节点（{@code circuit-power}）。
     */
    public boolean isPowerNode(String nodeId) {
        return nodeId != null && powerNodeIds.contains(nodeId);
    }

    /**
     * 是否电源框（shape 仍是 component 的电源图元）。
     */
    public boolean isPowerBox(String nodeId) {
        return nodeId != null && powerBoxIds.contains(nodeId);
    }

    /**
     * 电源节点 id 集合（保序）。
     */
    public Set<String> powerNodeIds() {
        return new LinkedHashSet<>(powerNodeIds);
    }

    /**
     * 电源框 id 集合（保序）。
     */
    public Set<String> powerBoxIds() {
        return new LinkedHashSet<>(powerBoxIds);
    }

    /**
     * 供电轨表（服务 I13）：按行号升序输出。
     *
     * @param powerNodeId 电源节点 id
     * @return 供电轨列表；非电源节点返回空列表
     */
    public List<Rail> railsOf(String powerNodeId) {
        SplitNode node = graph.source().node(powerNodeId);
        if (node == null) {
            return List.of();
        }
        List<String> labels = labelsOf(node);
        LinkedHashMap<Integer, List<String>> portsByRow = new LinkedHashMap<>();
        LinkedHashMap<Integer, Integer> wiresByRow = new LinkedHashMap<>();
        for (SplitPort port : node.ports()) {
            String portId = port.id();
            if (portId == null) {
                continue;
            }
            Matcher matcher = RAIL_PORT.matcher(portId);
            if (!matcher.matches()) {
                continue;
            }
            int row = Integer.parseInt(matcher.group(1));
            portsByRow.computeIfAbsent(row, k -> new ArrayList<>()).add(portId);
            wiresByRow.merge(row, countWires(powerNodeId, portId), Integer::sum);
        }
        List<Integer> rows = new ArrayList<>(portsByRow.keySet());
        rows.sort(Integer::compareTo);
        List<Rail> rails = new ArrayList<>();
        for (Integer row : rows) {
            String label = (row >= 1 && row <= labels.size()
                    && labels.get(row - 1) != null && !labels.get(row - 1).isBlank())
                    ? labels.get(row - 1)
                    : ("第" + row + "行");
            rails.add(new Rail(row, label, new ArrayList<>(portsByRow.get(row)),
                    wiresByRow.getOrDefault(row, 0)));
        }
        return rails;
    }

    /**
     * 接入「电源节点指定端口」的导线条数。
     */
    private int countWires(String powerNodeId, String portId) {
        int count = 0;
        for (SplitEdge edge : graph.source().edges()) {
            if (powerNodeId.equals(edge.sourceCell()) && portId.equals(edge.sourcePort())) {
                count++;
            }
            if (powerNodeId.equals(edge.targetCell()) && portId.equals(edge.targetPort())) {
                count++;
            }
        }
        return count;
    }

    /**
     * 读 {@code data.labels} 数组（第 i 行 ↔ {@code labels[i-1]}）。
     */
    private static List<String> labelsOf(SplitNode node) {
        List<String> labels = new ArrayList<>();
        JsonNode data = node.raw() == null ? null : node.raw().get("data");
        JsonNode labelsNode = data == null ? null : data.get("labels");
        if (labelsNode != null && labelsNode.isArray()) {
            for (JsonNode item : labelsNode) {
                labels.add(item == null || item.isNull() ? null : item.asText());
            }
        }
        return labels;
    }

    /**
     * 大小写不敏感 + 中文包含判定。
     */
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

    /** 便捷：Map 视图（调试/测试用），保序。 */
    Map<String, Boolean> debugPowerMap() {
        Map<String, Boolean> map = new LinkedHashMap<>();
        for (String id : graph.nodeIds()) {
            map.put(id, isPower(id));
        }
        return map;
    }
}
