package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * AI 拆分计划响应（{@code /split/plan/{diagramId}/ai}，服务 §5.2）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 采用<b>平铺</b>（复制 {@code SplitPlanVO} 字段 + 新增 AI 字段），前端可复用同一渲染逻辑。
 * 影子模式（默认）下 {@code groups}=确定性结果、{@code shadowPlan}=AI 计划；非影子下反向；
 * AI 降级时 {@code shadowPlan=null}（S4、§5.2）。
 */
@Data
@Schema(description = "AI 拆分计划响应")
public class AiSplitPlanVO implements Serializable {

    /**
     * 实际生效的分区：影子模式 = 确定性结果；非影子 = AI 计划；AI 失败 = 确定性降级结果
     */
    @Schema(description = "实际生效的分区")
    private List<SplitGroupVO> groups;

    /**
     * 与 groups 同源：AI 计划下 G6 禁重叠 → 恒空；影子/降级下 = 确定性 conflicts
     */
    @Schema(description = "跨规则冲突")
    private List<SplitConflictVO> conflicts;

    /**
     * 被拆散到多个分区的保险丝盒（同 plan 口径）
     */
    @Schema(description = "被拆散到多个分区的保险丝盒")
    private List<SplitContainerConflictVO> containerConflicts;

    /**
     * 一个元件都没匹配到的关键词（AI 计划恒空；影子/降级下 = 确定性）
     */
    @Schema(description = "未匹配关键词")
    private List<String> unmatchedKeywords;

    /**
     * 参与分组的元件总数（同 plan 口径）
     */
    @Schema(description = "参与分组的元件总数")
    private Integer totalNodes;

    /**
     * 未被任何分区接走的导线 id（同 plan 口径）
     */
    @Schema(description = "未被任何分区接走的导线 id")
    private List<String> droppedEdges;

    /**
     * 未归属导线数量
     */
    @Schema(description = "未归属导线数量")
    private Integer droppedEdgeCount;

    /**
     * AI 计划降级标记：模型不可用/超时/超轮次/闸门最终未过 → true
     */
    @Schema(description = "AI 计划降级标记")
    private Boolean degraded;

    /**
     * 降级原因（中文短句）；未降级 null
     */
    @Schema(description = "降级原因（未降级为 null）")
    private String degradeReason;

    /**
     * AI 种子展开后仍无成员的空分区种子（形如 {@code kw:雨刮} / {@code no:D6900A} / {@code unit:U99}），保序
     */
    @Schema(description = "AI 空分区种子（kw:/no:/unit: 前缀）")
    private List<String> unmatchedSeeds;

    /**
     * 影子对比计划：影子模式 = AI 计划；非影子 = 确定性计划；AI 降级时 null
     */
    @Schema(description = "影子对比计划")
    private SplitPlanVO shadowPlan;

    /**
     * AI 组级 reason（形如「组名：说明」，≤20 条）+ 全局 notes；只读展示
     */
    @Schema(description = "AI 解释（组级理由 + 全局说明）")
    private List<String> explanation;

    /**
     * AI 计划溯源（{planner:"ai", model, digestHash, params, lastGateReport}）
     */
    @Schema(description = "AI 计划溯源")
    private ProvenanceVO provenance;

    @Serial
    private static final long serialVersionUID = 1L;
}
