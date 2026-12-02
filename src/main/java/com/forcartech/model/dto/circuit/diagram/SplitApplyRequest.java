package com.forcartech.model.dto.circuit.diagram;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 拆分落库请求。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 只传 id 列表，不传 JSON：后端拿源图 JSON + 这些 id 重新切图。
 */
@Data
@Schema(description = "拆分落库请求")
public class SplitApplyRequest implements Serializable {

    /**
     * 源电路图ID（必须属于 path 上的 projectId）
     */
    @Schema(description = "源电路图ID")
    private Long sourceDiagramId;

    /**
     * 拆分批次标识，为空时后端生成 UUID
     */
    @Schema(description = "拆分批次标识，为空时后端生成 UUID")
    private String splitGroup;

    /**
     * 分区列表，顺序 = 返回 id 顺序
     */
    @Schema(description = "分区列表，顺序 = 返回 id 顺序")
    private List<SplitPart> parts;

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 单个分区（确认后的计划快照）。
     */
    @Data
    @Schema(description = "单个分区（确认后的计划快照）")
    public static class SplitPart implements Serializable {

        /**
         * 分区名（不能为空；落库截断到 200）
         */
        @Schema(description = "分区名（不能为空；落库截断到 200）")
        private String name;

        /**
         * 该分区的元件 id 列表
         */
        @Schema(description = "该分区的元件 id 列表")
        private List<String> nodeIds;

        /**
         * 该分区的导线 id 列表
         */
        @Schema(description = "该分区的导线 id 列表")
        private List<String> edgeIds;

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
