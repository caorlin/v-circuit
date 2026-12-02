package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 拆分分区 VO（M1 共 15 个字段；M2 追加 {@code supplyLabels} 后共 16 个，逐字对齐接口文档 §3.2）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 字段顺序与接口文档表格一致，一个不少。M2（2026-09-24）新增只读字段
 * {@code supplyLabels}（本组供电轨标签清单），置于末尾，不破坏既有字段顺序。
 */
@Data
@Schema(description = "拆分分区VO")
public class SplitGroupVO implements Serializable {

    /**
     * 分组标识
     */
    @Schema(description = "分组标识")
    private String key;

    /**
     * 默认名（用户可改名，落库以 apply 入参为准）
     */
    @Schema(description = "默认名")
    private String name;

    /**
     * 分组依据文案
     */
    @Schema(description = "分组依据")
    private String basis;

    /**
     * 成员元件 id
     */
    @Schema(description = "成员元件 id")
    private List<String> nodeIds;

    /**
     * 成员导线 id
     */
    @Schema(description = "成员导线 id")
    private List<String> edgeIds;

    /**
     * 元件数
     */
    @Schema(description = "元件数")
    private Integer nodeCount;

    /**
     * 导线数
     */
    @Schema(description = "导线数")
    private Integer edgeCount;

    /**
     * 跨区线数
     */
    @Schema(description = "跨区线数")
    private Integer crossEdgeCount;

    /**
     * 关键词直接命中的元件（≤3）
     */
    @Schema(description = "关键词直接命中的元件（≤3）")
    private List<String> seedLabels;

    /**
     * 沿途带出的元件（≤2）
     */
    @Schema(description = "沿途带出的元件（≤2）")
    private List<String> throughLabels;

    /**
     * 追到的边界（≤3，不含插件端子）
     */
    @Schema(description = "追到的边界（≤3）")
    private List<String> stopAtLabels;

    /**
     * 既没追到电源也没追到搭铁
     */
    @Schema(description = "回路是否开放")
    private Boolean openEnded;

    /**
     * 该规则里真正命中到元件的关键词
     */
    @Schema(description = "命中的关键词")
    private List<String> matchedKeywords;

    /**
     * 示例元件编号（≤5）
     */
    @Schema(description = "示例元件编号（≤5）")
    private List<String> sampleComponents;

    /**
     * 示例线号（≤3）
     */
    @Schema(description = "示例线号（≤3）")
    private List<String> sampleWires;

    /**
     * 本组的供电轨标签清单（只读，M2 新增）。
     *
     * <p>{@code POWER_RAIL} = 该轨组 labels（如 {@code ["IG1","IG2","IG3"]}）；
     * {@code CONTAINER} = 组内供电域标签；其它策略恒 {@code []}。
     */
    @Schema(description = "本组的供电轨标签清单（只读）")
    private List<String> supplyLabels;

    @Serial
    private static final long serialVersionUID = 1L;
}
