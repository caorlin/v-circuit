package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 保险丝盒被拆散 VO。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 字段逐字对齐接口文档 §3.2。
 */
@Data
@Schema(description = "保险丝盒被拆散VO")
public class SplitContainerConflictVO implements Serializable {

    /**
     * 盒子节点 id（shape = fuse_box）
     */
    @Schema(description = "盒子节点 id")
    private String containerId;

    /**
     * 盒子展示名
     */
    @Schema(description = "盒子展示名")
    private String containerLabel;

    /**
     * 盒内元件总数
     */
    @Schema(description = "盒内元件总数")
    private Integer nodeCount;

    /**
     * 盒内元件落到的分区 key（顺序与 groups 一致）
     */
    @Schema(description = "盒内元件落到的分区 key")
    private List<String> groupKeys;

    /**
     * 对应分区名
     */
    @Schema(description = "对应分区名")
    private List<String> groupNames;

    /**
     * 盒内元件展示名（≤5）
     */
    @Schema(description = "盒内元件展示名（≤5）")
    private List<String> sampleLabels;

    @Serial
    private static final long serialVersionUID = 1L;
}
