package com.forcartech.common.core.split.gate;

import com.forcartech.model.dto.graph.x6.ValidationError;

import java.util.ArrayList;
import java.util.List;

/**
 * 拆分计划闸门报告（服务 §2.3.2、S8）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 与 {@code CircuitGraphJsonValidatorTool} 的 {@code ValidationReport}
 * <b>同形</b>（{@code record(rule, path, msg, expected)}），新增聚合层。
 * {@code violationCount()} 是自审「严格递减才采纳」的唯一依据。
 * 违规上限 {@value #MAX_VIOLATIONS}，避免污染提示词。
 */
public record GateReport(boolean valid, List<ValidationError> violations) {

    /** 违规项上限（照 {@code CircuitGraphJsonValidatorTool.MAX_ERRORS}） */
    public static final int MAX_VIOLATIONS = 50;

    /**
     * 紧凑构造器：{@code violations} 兜底 + 截断，绝不返回 null。
     */
    public GateReport {
        violations = violations == null ? List.of() : List.copyOf(cap(violations));
    }

    /**
     * 违规项数（自审「严格递减」依据）。
     */
    public int violationCount() {
        return violations.size();
    }

    /**
     * 通过报告。
     */
    public static GateReport ok() {
        return new GateReport(true, List.of());
    }

    /**
     * 未通过报告（{@code valid=false}）。
     */
    public static GateReport fail(List<ValidationError> violations) {
        return new GateReport(false, violations);
    }

    /**
     * 摘要（用于日志）。
     */
    public String summary() {
        return valid ? "valid" : "invalid(" + violations.size() + ")";
    }

    private static List<ValidationError> cap(List<ValidationError> errors) {
        return errors.size() <= MAX_VIOLATIONS ? errors : new ArrayList<>(errors.subList(0, MAX_VIOLATIONS));
    }
}
