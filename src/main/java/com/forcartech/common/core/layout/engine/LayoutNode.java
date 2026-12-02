package com.forcartech.common.core.layout.engine;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 布局引擎的节点模型（一个渲染单元 = 一个 X6 节点）。
 *
 * @author zyj
 * @date 2026/9/16
 * @description
 * <p>与 {@link com.forcartech.model.dto.graph.relationship.CircuitGraph.CircuitNode} 的区别：
 * <ul>
 *   <li>已解析尺寸与 shape，可直接参与几何计算；尺寸在端口挂载后由
 *       {@link NodeAutoSizer} 按框内文字宽度自适应回填；</li>
 *   <li>已归入语义带 {@link #band}；</li>
 *   <li>对接插件带插件标识与 pin 序号，用于「同组垂直聚拢、pin 升序」；</li>
 *   <li>绞接点拆分后每个实例是独立节点（{@link #splitOriginId} 记录来源）；</li>
 *   <li>不含坐标，坐标由引擎回填。</li>
 * </ul>
 * <p>可变对象（{@code rank}/{@code x}/{@code y} 由布局过程写入），仅在单次布局调用内流转，不跨线程共享。
 */
@Getter
public class LayoutNode {

    /** 节点 id，直接输出为 {@code nodes[].id} */
    private final String id;

    /** 后端语义类型：component / partial_component / plugin / hinge / ground / fuse */
    private final String type;

    /** 前端已注册 shape */
    private final String shape;

    /** 显示文本（X6 {@code nodes[].label}） */
    private final String label;

    /**
     * 节点宽高（渲染尺寸）。
     *
     * <p>非 {@code final}：初值取 {@link LayoutConstants#sizeOf(String)} 的基线尺寸，
     * 端口挂载后由 {@link NodeAutoSizer} 按框内文字宽度撑开（见 {@link #resize(double, double)}）。
     */
    private double width;

    private double height;

    /** 语义带：0=电源区，1=信号区，2=接地区 */
    private final int band;

    /** 对接插件的插件标识（如 {@code IC90M_IC90F}）；非对接插件为 null */
    private final String pluginGroupKey;

    /** 对接插件在组内的 pin 序号；非对接插件为 null */
    private final Integer pluginPin;

    /** 绞接点拆分前的原始编号；未拆分节点为 null */
    private final String splitOriginId;

    /** 是否为按导线端点补建的节点（输入 nodes 里原本没有） */
    private final boolean synthetic;

    private final List<Port> ports = new ArrayList<>();

    /** 所在层号（rank 越小越靠上） */
    @Setter
    private int rank;

    /** 左上角坐标 */
    @Setter
    private double x;

    @Setter
    private double y;

    public LayoutNode(String id, String type, String shape, String label,
                      double width, double height, int band,
                      String pluginGroupKey, Integer pluginPin,
                      String splitOriginId, boolean synthetic) {
        this.id = id;
        this.type = type;
        this.shape = shape;
        this.label = label;
        this.width = width;
        this.height = height;
        this.band = band;
        this.pluginGroupKey = pluginGroupKey;
        this.pluginPin = pluginPin;
        this.splitOriginId = splitOriginId;
        this.synthetic = synthetic;
    }

    /** 节点右边界 */
    public double right() {
        return x + width;
    }

    /**
     * 回填自适应尺寸（{@link NodeAutoSizer} 专用）。
     *
     * <p>刻意不做成通用 setter：尺寸只能在「端口已挂载、坐标尚未计算」的窗口内被改一次，
     * 用命名方法把约束写在调用点上，避免后续被别处随手改写导致坐标与渲染尺寸不一致。
     */
    void resize(double width, double height) {
        this.width = width;
        this.height = height;
    }

    /** 节点下边界 */
    public double bottom() {
        return y + height;
    }

    /** 中心 y */
    public double centerY() {
        return y + height / 2;
    }

    /** 中心 x */
    public double centerX() {
        return x + width / 2;
    }

    /** 是否为对接插件（需要 top/bottom 端口约束与分组聚拢） */
    public boolean isTerminal() {
        return LayoutConstants.SHAPE_TERMINAL.equals(shape);
    }

    /**
     * 是否无端口。
     *
     * <p>只有绞接点是无端口形状 —— 它靠节点中心（不指定 port）接线。
     * {@code fuse_box} 曾经也在这一组，但保险盒在真实数据里确实会引出导线
     * （如 IP79-1/IP79-2），因此改为与普通元件一样在端点处挂载端口。
     */
    public boolean isPortless() {
        return LayoutConstants.SHAPE_HINGE.equals(shape);
    }

    /**
     * 按 id 找端口。
     */
    public Optional<Port> findPort(String portId) {
        if (portId == null) {
            return Optional.empty();
        }
        for (Port port : ports) {
            if (portId.equals(port.getId())) {
                return Optional.of(port);
            }
        }
        return Optional.empty();
    }

    /**
     * 取端口，不存在则创建（按 id 去重场景）。
     */
    public Port port(String portId, String pinNo, String definition, String group) {
        Optional<Port> exists = findPort(portId);
        if (exists.isPresent()) {
            Port port = exists.get();
            // 已有端口补全定义：只在原值为空时写入，避免同 pinNo 接多线时被后来的覆盖
            if (isBlank(port.getDefinition()) && !isBlank(definition)) {
                port.setDefinition(definition);
            }
            return port;
        }
        Port port = new Port(portId, pinNo, definition, group);
        ports.add(port);
        return port;
    }

    /**
     * 追加端口（不去重，对接插件「每根导线独占端口」场景）。
     */
    public Port appendPort(String portId, String pinNo, String definition, String group) {
        Port port = new Port(portId, pinNo, definition, group);
        ports.add(port);
        return port;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /**
     * 节点上的连接桩。
     *
     * @author zyj
     * @date 2026/9/16
     * @description {@code id} 是前端绘制在节点框外的连接桩编号；{@code definition} 绘制在框内。
     * {@code group} 初值表示硬约束（{@code L}→top、{@code R}→bottom），null 表示待二着色求解。
     */
    @Getter
    public static class Port {

        private final String id;

        /** 针脚标签，形如 {@code CN08_1}；可为空 */
        private final String pinNo;

        /** 本端针脚功能，优先来自 {@code source/target.definition}。 */
        @Setter
        private String definition;

        /** top / bottom */
        @Setter
        private String group;

        /** 沿节点边的位置（本地坐标）；空时沿用 X6 默认等分，优化只改变位置，不改变针脚身份。 */
        @Setter
        private Double along;

        /**
         * 该分组是否为「硬约束」（由输入 pin 标记 {@code L}/{@code R} 直接给定）。
         *
         * <p>硬约束不会被二着色改写，也用于区分「数据本身就要求同侧」与
         * 「二着色无种子时的临时赋值」——后者会由 {@code refinePortGroups} 按实际几何重排。
         */
        @Getter
        private final boolean hardGroup;

        public Port(String id, String pinNo, String definition, String group) {
            this.id = id;
            this.pinNo = pinNo;
            this.definition = definition;
            this.group = group;
            this.hardGroup = group != null;
        }

        /**
         * 分组是否已确定。
         *
         * <p>建端口时由输入 pin 标记（{@code L}/{@code R}）直接给定的为硬约束；
         * 纯数字 pin（对接插件）为 null，留给二着色求解。
         */
        public boolean hasGroup() {
            return group != null;
        }
    }
}
