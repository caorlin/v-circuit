package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 拆分规划响应。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 字段逐字对齐接口文档 §3.2。
 */
@Data
@Schema(description = "拆分规划VO")
public class SplitPlanVO implements Serializable {

    /**
     * 分区列表（按元件数降序、同数量按 key 升序）
     */
    @Schema(description = "分区列表")
    private List<SplitGroupVO> groups;

    /**
     * 跨规则冲突（SEMANTIC 恒空）
     */
    @Schema(description = "跨规则冲突（SEMANTIC 恒空）")
    private List<SplitConflictVO> conflicts;

    /**
     * 被拆散到多个分区的保险丝盒
     */
    @Schema(description = "被拆散到多个分区的保险丝盒")
    private List<SplitContainerConflictVO> containerConflicts;

    /**
     * 一个元件都没匹配到的关键词（SEMANTIC 恒空）
     */
    @Schema(description = "一个元件都没匹配到的关键词（SEMANTIC 恒空）")
    private List<String> unmatchedKeywords;

    /**
     * 参与分组的元件总数（不计容器盒）
     */
    @Schema(description = "参与分组的元件总数（不计容器盒）")
    private Integer totalNodes;

    /**
     * 未被任何分区接走的导线 id（这些线在拆分产物里不会出现，必须提示用户）
     */
    @Schema(description = "未被任何分区接走的导线 id（拆分产物里会看不到它们）")
    private List<String> droppedEdges;

    /**
     * 未归属导线数量
     */
    @Schema(description = "未归属导线数量")
    private Integer droppedEdgeCount;

    /**
     * 是否降级（M2 新增）。
     *
     * <p>{@code POWER_RAIL} 无可用供电轨 / {@code CONTAINER} 无保险丝盒容器时**降级**为
     * {@code connected} 语义，置 {@code true}；其它策略或未降级恒 {@code false}。
     */
    @Schema(description = "是否降级（POWER_RAIL 无可用供电轨 / CONTAINER 无容器盒时置 true）")
    private Boolean degraded;

    /**
     * 降级原因（中文短句，M2 新增）；未降级为 {@code null}。
     */
    @Schema(description = "降级原因（未降级为 null）")
    private String degradeReason;

    /**
     * AI 种子展开后仍无成员的空分区种子（形如 {@code kw:雨刮} / {@code no:D6900A} / {@code unit:U99}）。
     *
     * <p>M3（2026-09-24）新增。确定性策略（KEYWORD/SEMANTIC/POWER_RAIL/CONTAINER）<b>恒 {@code []}</b>，
     * 只有 AI 计划（{@code /ai}）才可能非空。
     */
    @Schema(description = "AI 空分区种子（确定性策略恒空）")
    private List<String> unmatchedSeeds;

    /**
     * AI 计划溯源（M3 填充 {planner,model,digestHash,params,lastGateReport}）。
     *
     * <p>⚠ <b>确定性策略恒 {@code null}</b>（口径不变）；类型由 M1/M2 的 {@code Object} 收窄为
     * {@link ProvenanceVO}（既有测试仅 {@code assertNull}，收窄安全）。
     */
    @Schema(description = "AI 计划溯源（确定性策略恒 null）")
    private ProvenanceVO provenance;

    @Serial
    private static final long serialVersionUID = 1L;
}
