package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * AntV X6 图数据（模型输出的强类型载体）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 对应 {@code {"nodes":[...],"edges":[...]}}。所有 record 均声明
 * {@code ignoreUnknown=true}：模型多吐一个 zIndex / connector 不能让整份判为非法。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6Graph(List<X6Node> nodes, List<X6Edge> edges, String layout,
                      @JsonInclude(JsonInclude.Include.NON_NULL) Integer layoutVersion) {

    /**
     * 兼容构造：不携带 {@code layoutVersion} 的旧调用点 / 旧数据。
     *
     * <p>{@code layout} 值<b>刻意保持</b>为 {@link #LAYOUT_DETERMINISTIC}（{@code "deterministic"}）：
     * 线上前端用 {@code layout === 'deterministic'} 判定「原样采用后端坐标」，改成新值会让当前前端
     * 把它当无标记 → 回退 dagre 重算、覆盖后端排版。新版坐标契约改用新增的
     * {@link LayoutVersion#CURRENT} 表达，前端后续按 {@code layoutVersion} 判断。
     */
    public X6Graph(List<X6Node> nodes, List<X6Edge> edges, String layout) {
        this(nodes, edges, layout, null);
    }

    /**
     * 坐标契约版本。
     *
     * <p>用于在<b>不改 {@code layout} 值</b>的前提下表达「这是新版坐标契约」，
     * 供前端按版本号渐进升级（旧前端忽略未知字段，行为不变）。
     */
    public static final class LayoutVersion {
        /** v2：坐标 100% 网格吸附 + 四向端口 + 正交折点（本次排版本）。 */
        public static final int CURRENT = 2;

        private LayoutVersion() {
        }
    }

    /** 同一插件标识的连接桩 x 坐标允许的偏差 */
    private static final double X_ALIGN_TOLERANCE = 0.5;

    /**
     * 坐标系来源标记：{@code deterministic} 表示 nodes[].position 由后端确定性布局引擎算出，
     * 前端必须<b>原样采用</b>，不得再用 Dagre 之类的自动布局重算（重算会覆盖坐标，
     * 拆桩后的插件列、电源/接地分带会全部失效）。
     *
     * <p>为空则说明坐标是模型给的（AI 路径）或历史数据，维持"前端自行布局"的旧行为。
     * 该字段随 JSON 落库，前端保存画布时需要原样带回，否则重新打开会丢失标记。
     */
    public static final String LAYOUT_DETERMINISTIC = "deterministic";

    /** 是否使用后端确定性布局坐标。 */
    public boolean deterministicLayout() {
        return LAYOUT_DETERMINISTIC.equalsIgnoreCase(layout);
    }

    public List<X6Node> nodes() {
        return nodes == null ? List.of() : nodes;
    }

    public List<X6Edge> edges() {
        return edges == null ? List.of() : edges;
    }

    /**
     * 按 id 建立节点索引（重复 id 保留首个）。
     */
    public Map<String, X6Node> nodeById() {
        Map<String, X6Node> map = new LinkedHashMap<>();
        for (X6Node node : nodes()) {
            if (node != null && node.id() != null) {
                map.putIfAbsent(node.id(), node);
            }
        }
        return map;
    }

    /**
     * 对接插件连接桩问题（rule 7）。
     *
     * @author zyj
     * @date 2026/9/15
     * @description 校验器（rule 7）与评分器（ruleGrouped）共用同一判定，避免规则漂移。
     *
     * <p><b>2026-09-17 改口径</b>：原先要求「同一插件的所有桩必须垂直聚拢成列」，实测会把
     * 15 个桩拉成 1700px+ 的天梯，把设备整体挤到画布底部。现在每个桩是独立节点、由重心法
     * 贴到各自导线端点旁，同组的视觉关联靠桩上的插件码 + pin 号表达；同列时的 pin 排序
     * 也不再约束（重心法下顺序不可控，强校验会反复误报）。因此只保留一条硬要求：
     * 每个连接桩必须能解析出 pin 序号（必须标明 pin）。
     */
    public record GroupingIssue(int nodeIndex, String msg, String expected) {
    }

    /**
     * 返回首个对接插件连接桩问题；无问题时返回空。
     */
    public Optional<GroupingIssue> firstGroupingIssue() {
        List<X6Node> list = nodes();
        for (int i = 0; i < list.size(); i++) {
            X6Node node = list.get(i);
            if (node == null || !"circuit-terminal".equals(node.normalizedShape())) {
                continue;
            }
            if (node.pluginGroupKey() != null && node.pluginPin() == null) {
                return Optional.of(new GroupingIssue(i,
                        "对接插件的连接桩未标明 pin 序号", "id 末段应为纯数字 pin，如 CN08《IP69_3"));
            }
        }
        return Optional.empty();
    }
}
