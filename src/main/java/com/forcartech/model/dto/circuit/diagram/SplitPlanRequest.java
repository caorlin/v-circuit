package com.forcartech.model.dto.circuit.diagram;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 拆分规划请求。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 只读规划：{@code KEYWORD}=关键词 + 回路追踪；{@code SEMANTIC}=属性聚类。
 */
@Data
@Schema(description = "拆分规划请求")
public class SplitPlanRequest implements Serializable {

    /**
     * KEYWORD=关键词+回路追踪；SEMANTIC=属性聚类（trim + 大写归一，未知报 40000）
     */
    @Schema(description = "KEYWORD=关键词+回路追踪；SEMANTIC=属性聚类")
    private String strategy;

    /**
     * 关键词规则，strategy=KEYWORD 时必填
     */
    @Schema(description = "关键词规则，strategy=KEYWORD 时必填")
    private List<SplitRule> rules;

    /**
     * 是否沿线追到电源/搭铁，默认 true（仅 KEYWORD 生效）
     */
    @Schema(description = "是否沿线追到电源/搭铁，默认 true")
    private Boolean trace;

    /**
     * 属性聚类策略：auto/harness/module/prefix/connected（大小写不敏感）
     */
    @Schema(description = "属性聚类策略：auto/harness/module/prefix/connected")
    private String semanticStrategy;

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 一条规则 = 一张子图。
     */
    @Data
    @Schema(description = "一条规则 = 一张子图")
    public static class SplitRule implements Serializable {

        /**
         * 分区名，为空时后端给默认名「第 N 部分」
         */
        @Schema(description = "分区名，为空时后端给默认名")
        private String name;

        /**
         * 关键词列表（trim + 去重，空词规则丢弃）
         */
        @Schema(description = "关键词列表")
        private List<String> keywords;

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
