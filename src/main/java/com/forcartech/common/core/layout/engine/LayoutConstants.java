package com.forcartech.common.core.layout.engine;

import com.forcartech.model.enums.CircuitNodeTypeEnum;

import java.util.Locale;
import java.util.Set;

/**
 * 确定性布局引擎的尺寸、间距与语义常量。
 *
 * @author zyj
 * @date 2026/9/16
 * @description
 * <p><b>尺寸必须与前端 {@code CircuitDiagramViewer.vue} 的 {@code SHAPE_SIZES} 保持一致</b>，
 * 否则后端算出的坐标与前端实际渲染尺寸不符，相邻节点会重叠。前端改动尺寸时这里要同步。
 * <p>这里定义的是<b>基线尺寸</b>；元件类节点（{@code circuit-component} /
 * {@code circuit-component-incomplete}）的实际尺寸由 {@link NodeAutoSizer} 按文字宽度撑开后
 * <b>随 JSON 下发给前端</b>（前端 {@code item.size} 优先于 {@code SHAPE_SIZES}），
 * 因此「后端按哪个尺寸算坐标」与「前端按哪个尺寸渲染」始终是同一个值。
 * <p>间距取自技能文档 {@code SKILL.md}「阶段二：节点位置」与「自检」两节：
 * 行间距 ≥220、列间距 ≥140、节点间距 ≥180、插件同组间距 120。
 * 这里取「边缘间距」语义 —— 同层相邻节点边缘相距 {@link #NODE_GAP}(140) 时，
 * 中心距 = 140 + 节点宽 ≥ 280，同时满足上述三条要求。
 */
public final class LayoutConstants {

    private LayoutConstants() {
    }

    // ------------------------------------------------------------------ 节点尺寸

    /** 普通元件 140×100（高按设计口径 25mm × 4 单位/mm） */
    public static final double W_COMPONENT = 140;
    public static final double H_COMPONENT = 100;

    /** 部分节点（孔位未标全）与普通元件同尺寸 */
    public static final double W_PARTIAL = 140;
    public static final double H_PARTIAL = 100;

    /**
     * 对接插件连接桩 11.12×27.912（前端 {@code circuit-terminal}）。
     *
     * <p>口径：2.78×6.978mm × 4 单位/mm（《节点高度和宽度》文件；与前端 register.ts / SHAPE_SIZES 一致）。
     */
    public static final double W_TERMINAL = 11.12;
    public static final double H_TERMINAL = 27.912;

    /** 接地节点 19.476×6.068（4.869×1.517mm × 4 单位/mm，《节点高度和宽度》文件） */
    public static final double W_GROUND = 19.476;
    public static final double H_GROUND = 6.068;

    /** 绞接点：X6 内置 circle 8×8（2×2mm × 4 单位/mm，《节点高度和宽度》文件） */
    public static final double W_HINGE = 8;
    public static final double H_HINGE = 8;

    /** 保险丝盒 200×104（高按设计口径 26mm × 4 单位/mm） */
    public static final double W_FUSE_BOX = 200;
    public static final double H_FUSE_BOX = 104;

    // ------------------------------------------------------------------ 自适应尺寸

    /**
     * 节点名称字号（px）。
     *
     * <p>与前端 `nodes/ComponentNode.vue` 的 `.comp-name` / `.node-name` 一致，改一处必须同步。
     */
    public static final double FONT_NODE_NAME = 11;

    /**
     * 端口标签字号（px）。
     *
     * <p>与前端 `CircuitDiagramViewer.vue` 的 `PORT_LABEL_ATTRS.fontSize` 一致：
     * 框外的 {@code label}（针脚编号）与框内的 {@code defLabel}（针脚定义）都用这个字号。
     */
    public static final double FONT_PORT_LABEL = 9;

    /**
     * 同一条边上相邻端口标签之间要求的最小水平间隔（px）。
     *
     * <p>取值参考「一个汉字的间隙」在 9px 字号下约 0.9 em，视觉上刚好能把两组文字分开。
     */
    public static final double PORT_LABEL_GAP = 8;

    /** 端口标签到节点左右边界的最小留白（px），仅在单端口时起作用 */
    public static final double PORT_LABEL_EDGE_PADDING = 4;

    /** 节点名称左右单侧留白（px） */
    public static final double NAME_PADDING = 10;

    /**
     * 器件名渲染可用宽度占节点宽度的比例（与前端 {@code .comp-name { max-width: 90% }} 同源）。
     *
     * <p>前端 {@code ComponentNode.vue} 把器件名渲染在 {@code <div class="comp-name">} 里，
     * CSS 为 {@code max-width: 90%; white-space: nowrap; text-overflow: ellipsis} ——
     * 宽度不够时名字会被省略号截断。要让名字<b>完整显示</b>，后端撑开的方框必须满足
     * {@code width ≥ nameWidth / 0.9}，而不仅是旧的 {@code nameWidth + 2*留白} 口径。
     * <p><b>与前端强耦合</b>：前端改 {@code 90%} 时必须同步改这里，否则「后端按 A 宽度撑开、
     * 前端按 90% 截断」会导致名字仍被省略号吃掉 —— 这条注释就是用来兜住「两处不同步」的坑。
     */
    public static final double NAME_MAX_WIDTH_RATIO = 0.9;

    /**
     * 自适应宽度的提示阈值（px）。
     *
     * <p>超过此值只记 WARN 不截断 —— 截断会让文字重新叠起来，与自适应目的相悖；
     * 记日志是为了让「异常数据把某个节点拉得过宽」可被观测到。
     */
    public static final double W_COMPONENT_NOTICE = 400;

    // ------------------------------------------------------------------ 间距

    /** 画布起始偏移，保证不出现负坐标 */
    public static final double BEGIN_X = 50;
    public static final double BEGIN_Y = 50;

    /** 相邻层（rank）之间的垂直边缘间距 */
    public static final double RANK_GAP = 220;

    /** 同层相邻节点之间的水平边缘间距 */
    public static final double NODE_GAP = 140;

    /** 连通块之间的水平间距 */
    public static final double BLOCK_GAP_X = 240;

    /** 连通块之间的垂直间距 */
    public static final double BLOCK_GAP_Y = 240;

    /** 块间打包的换行宽度：超过则另起一行 */
    public static final double BLOCK_ROW_WIDTH = 2400;

    /**
     * 同一绞接点拆分出的相邻圆点之间的最小水平间距（净空，不含圆点自身 20px）。
     *
     * <p>实际间距由 {@code CircuitLayoutEngine.hingeRowGap} 按圆点右侧的编号文字宽度撑开 ——
     * 拆分出的圆点会在右边显示原编号（如 {@code SP_DTIP02A1}，约 61px 宽），
     * 若固定 48px，编号的后半截会被下一个圆点压住。
     */
    public static final double HINGE_STACK_GAP = 48;

    /**
     * 绞接点编号文字相对圆点框左缘的起始偏移（px）。
     *
     * <p><b>必须与前端 {@code CircuitDiagramViewer.vue} 中 circle 节点 {@code attrs.label.refX}
     * 保持一致</b>：后端按这个偏移预算编号占用的宽度，前端按同一个偏移绘制文字；
     * 两边不同步会出现「后端算够了、前端仍叠字」。
     */
    public static final double HINGE_LABEL_OFFSET = 22;

    /** 绞接点编号字号（px），与前端 circle 节点 {@code attrs.label.fontSize} 一致 */
    public static final double FONT_HINGE_LABEL = 9;

    /** 绞接点编号右端与下一个圆点之间的最小留白（px） */
    public static final double HINGE_LABEL_PADDING = 6;

    /** 重心法迭代轮数（固定值保证确定性） */
    public static final int BARYCENTER_ROUNDS = 4;

    /** 中线对齐后处理的迭代轮数 */
    public static final int ALIGN_ROUNDS = 2;

    // ------------------------------------------------------------------ 栅格与版本（v2 契约）

    /**
     * 输出坐标的网格步长（px）。
     *
     * <p>所有导出节点的 {@code position.x/y} 必须是它的整数倍（{@code gridSnapRate == 1.0}）：
     * 对齐到同一栅格后，相邻节点、端口、正交折线才会落在同一批纵向/横向通道上，
     * 观感「整齐」的本质就是共线。取 8 是「足够细不损失布局自由度、足够粗能吸收浮点误差」的折中。
     */
    public static final double GRID_STEP = 8;

    /**
     * 坐标契约版本（写入 {@link com.forcartech.model.dto.graph.x6.X6Graph#layoutVersion()}）。
     *
     * <p><b>不改 {@code layout} 值</b>（仍是 {@code "deterministic"}），只用版本号表达新契约，
     * 避免线上前端把它当无标记而回退 dagre 覆盖后端坐标（见 T01 决策）。
     */
    public static final int LAYOUT_VERSION = 2;

    // ------------------------------------------------------------------ 间距与节点尺寸联动

    /**
     * 间距比例：相邻节点（层内水平 / 层间垂直）的最小边缘间距按「前一个节点尺寸 × 该比例」适度放大。
     *
     * <p>旧的 {@code NODE_GAP=140} / {@code RANK_GAP=220} 是死值，但节点宽度由
     * {@link NodeAutoSizer} 自适应撑开（真实数据里可达 1125px）。死值 + 宽节点 = 相邻节点
     * 视觉上「挤在一起」或「隔太远」，都是排版乱的来源。改为
     * {@code max(基础间距, padRatio × 节点尺寸)}，让间距随尺寸联动。
     */
    public static final double PAD_RATIO = 0.35;

    // ------------------------------------------------------------------ 目标函数与搜索预算

    /**
     * 目标函数权重（{@link com.forcartech.common.core.layout.LayoutObjective}）。
     *
     * <p>{@code J = 10·cross + 2·bend + 50·diag + 100·overlap + 5·labelOverlap
     * + 1·align + 0.1·grid + 0.5·compact}，{@code J} 越小越好。
     * {@code diag}（对角线段）与 {@code overlap}（节点重叠）视为硬约束，权重远高于其余项。
     */
    public static final double W_CROSSING = 10;
    public static final double W_BEND = 2;
    public static final double W_DIAGONAL = 50;
    public static final double W_OVERLAP = 100;
    public static final double W_LABEL_OVERLAP = 5;
    public static final double W_ALIGN = 1;
    public static final double W_GRID = 0.1;
    public static final double W_COMPACT = 0.5;

    /** 局部搜索预算：时间上限（毫秒）。 */
    public static final long SEARCH_BUDGET_MS = 200;

    /** 局部搜索预算：最大评估轮数（与时间上限取先到者，保证大图也能及时收敛）。 */
    public static final int SEARCH_BUDGET_ROUNDS = 200;

    // ------------------------------------------------------------------ shape

    public static final String SHAPE_COMPONENT = "circuit-component";
    public static final String SHAPE_PARTIAL = "circuit-component-incomplete";
    public static final String SHAPE_TERMINAL = "circuit-terminal";
    public static final String SHAPE_GROUND = "circuit-ground";
    public static final String SHAPE_HINGE = "circle";
    public static final String SHAPE_FUSE_BOX = "fuse_box";
    public static final String SHAPE_POWER = "circuit-power";

    /** 端口分组 */
    public static final String GROUP_TOP = "top";
    public static final String GROUP_BOTTOM = "bottom";
    /** 端口分组（v2 四向）：同层水平相邻的边改用左右侧端口，避免斜折。 */
    public static final String GROUP_LEFT = "left";
    public static final String GROUP_RIGHT = "right";

    /**
     * 端口四向分组集合（顺序固定，保证遍历确定性）。
     *
     * <p>{@code circuit-terminal} 仍受硬约束只能用 top/bottom（校验 rule 3 与前端插件符号只支持上下）；
     * 其余节点可用四向。
     */
    public static final java.util.List<String> ALL_GROUPS = java.util.List.of(
            GROUP_TOP, GROUP_BOTTOM, GROUP_LEFT, GROUP_RIGHT);

    /** 端口分组中表示「上侧」的 pin 标记 */
    public static final String PIN_TOP_MARK = "L";
    /** 端口分组中表示「下侧」的 pin 标记 */
    public static final String PIN_BOTTOM_MARK = "R";

    // ------------------------------------------------------------------ 语义带

    /** 首带：电源区（保险丝盒 / 保险丝 / 蓄电池） */
    public static final int BAND_POWER = 0;
    /** 中带：信号与元件区 */
    public static final int BAND_SIGNAL = 1;
    /** 末带：接地区 */
    public static final int BAND_GROUND = 2;

    /**
     * 带序在 rank 中的权重。
     *
     * <p>{@code rank = band * BAND_RANK_WEIGHT + 带内层号}，权重远大于带内层数，
     * 保证「接地一定排在所有信号节点之下」由算法保证，而不是靠调参。
     */
    public static final int BAND_RANK_WEIGHT = 1000;

    /** 保险丝盒框架节点的 id */
    public static final String FUSE_BOX_ID = "FUSEBOX";

    /** 电源类名称关键词（命中即归入首带；拆分侧电源判定复用同一份关键词表，勿另建第二份） */
    public static final Set<String> POWER_KEYWORDS = Set.of("蓄电池", "电源", "电池正极", "主继电器", "保险丝盒");

    /** 接地类名称关键词（命中即归入末带，SKILL.md 要求「搭铁」一律按接地处理） */
    private static final Set<String> GROUND_KEYWORDS = Set.of("搭铁", "接地");

    /**
     * 语义类型 → 前端 shape。
     *
     * @param type 后端 {@link CircuitNodeTypeEnum#getType()} 之一
     * @return 未知类型回退为 {@link #SHAPE_COMPONENT}
     */
    public static String shapeOf(String type) {
        if (type == null) {
            return SHAPE_COMPONENT;
        }
        return switch (type.trim().toLowerCase(Locale.ROOT)) {
            case "plugin" -> SHAPE_TERMINAL;
            case "partial_component" -> SHAPE_PARTIAL;
            case "ground" -> SHAPE_GROUND;
            case "hinge" -> SHAPE_HINGE;
            case "fuse" -> SHAPE_FUSE_BOX;
            case "power" -> SHAPE_POWER;
            default -> SHAPE_COMPONENT;
        };
    }

    /**
     * 节点尺寸（宽, 高），按 shape 查表。
     *
     * <p><b>这是「基线 / 最小尺寸」，不是最终尺寸</b>：{@link NodeAutoSizer} 会在端口挂载后
     * 按框内文字的实际宽度把元件类节点撑宽（文字叠字问题），最终尺寸以
     * {@link LayoutNode#getWidth()} 与下发的 {@code nodes[].size} 为准。
     * 本方法保留给「拿不到 LayoutNode 的场景」兜底，如评分器与测试辅助。
     */
    public static double[] sizeOf(String shape) {
        if (shape == null) {
            return new double[]{W_COMPONENT, H_COMPONENT};
        }
        return switch (shape) {
            case SHAPE_TERMINAL -> new double[]{W_TERMINAL, H_TERMINAL};
            case SHAPE_GROUND -> new double[]{W_GROUND, H_GROUND};
            case SHAPE_HINGE -> new double[]{W_HINGE, H_HINGE};
            case SHAPE_FUSE_BOX -> new double[]{W_FUSE_BOX, H_FUSE_BOX};
            case SHAPE_PARTIAL -> new double[]{W_PARTIAL, H_PARTIAL};
            default -> new double[]{W_COMPONENT, H_COMPONENT};
        };
    }

    /**
     * 判定节点所属语义带。
     *
     * <p>判定优先级：接地关键词 → 电源类型/关键词 → 默认中带。
     * 接地优先于电源，避免「蓄电池搭铁」这类名称同时命中两侧时被划到首带。
     *
     * @param type     后端语义类型
     * @param nodeName 节点名称，可为空
     */
    public static int bandOf(String type, String nodeName) {
        String name = nodeName == null ? "" : nodeName.trim();
        if (containsAny(name, GROUND_KEYWORDS) || "ground".equalsIgnoreCase(safeTrim(type))) {
            return BAND_GROUND;
        }
        if ("fuse".equalsIgnoreCase(safeTrim(type)) || containsAny(name, POWER_KEYWORDS)) {
            return BAND_POWER;
        }
        return BAND_SIGNAL;
    }

    /**
     * 判定名称是否命中电源关键词（大小写不敏感，与 {@link #bandOf} 内 {@code containsAny} 同源）。
     *
     * <p>拆分侧「电源框」兜底判定（shape 仍是 {@code circuit-component}、样式桶是
     * {@code circuit-power-box} 或 {@code data.type} 含 power/电源）复用本方法，
     * 禁止另建第二份关键词表，否则两处口径必然漂移。
     *
     * @param name 节点名称 / 标签
     * @return 命中返回 true；入参为空返回 false
     */
    public static boolean isPowerKeyword(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        return containsAny(name, POWER_KEYWORDS);
    }

    private static boolean containsAny(String text, Set<String> keywords) {
        if (text.isEmpty()) {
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

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }
}
