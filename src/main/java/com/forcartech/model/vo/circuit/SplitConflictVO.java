package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 跨规则冲突 VO。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 字段逐字对齐接口文档 §3.2。
 */
@Data
@Schema(description = "跨规则冲突VO")
public class SplitConflictVO implements Serializable {

    /**
     * 冲突元件 id
     */
    @Schema(description = "冲突元件 id")
    private String nodeId;

    /**
     * 冲突元件展示名
     */
    @Schema(description = "冲突元件展示名")
    private String label;

    /**
     * 命中明细
     */
    @Schema(description = "命中明细")
    private List<Hit> hits;

    /**
     * 裁决后归属分组 key
     */
    @Schema(description = "裁决后归属分组 key")
    private String ownerKey;

    /**
     * 裁决后归属分组名
     */
    @Schema(description = "裁决后归属分组名")
    private String ownerName;

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 命中明细。
     */
    @Data
    @Schema(description = "命中明细")
    public static class Hit implements Serializable {

        /**
         * 命中的关键词
         */
        @Schema(description = "命中的关键词")
        private String keyword;

        /**
         * 规则下标
         */
        @Schema(description = "规则下标")
        private Integer ruleIndex;

        /**
         * 规则名
         */
        @Schema(description = "规则名")
        private String ruleName;

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
