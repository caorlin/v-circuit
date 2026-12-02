package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 电路图拆分计划审计表（{@code circuit_split_plan_audit}，服务 §6.2、S7）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 只落审计、<b>不影响源图/新图</b>。表结构逐字照设计方案 §6.2；
 * DDL 只沉淀不执行（{@code sql/circuit_split_increment.sql} 追加）。
 */
@TableName(value = "circuit_split_plan_audit")
@Data
public class CircuitSplitPlanAudit implements Serializable {

    /**
     * 主键（雪花）
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 项目ID
     */
    private Long projectId;

    /**
     * 源电路图ID
     */
    private Long sourceDiagramId;

    /**
     * planner：ai / deterministic
     */
    private String strategy;

    /**
     * 语义摘要 SHA-256（复现用）
     */
    private String digestHash;

    /**
     * AI 原始计划 JSON
     */
    private String planJson;

    /**
     * 种子展开后的计划（apply 输入）
     */
    private String resolvedJson;

    /**
     * 闸门报告（每轮违规项数）
     */
    private String gateReport;

    /**
     * 模型标识
     */
    private String model;

    /**
     * 是否降级回落
     */
    private Boolean degraded;

    /**
     * 创建人
     */
    private Long createdBy;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}
