package com.forcartech.model.dto.graph.x6;

import java.util.List;

/**
 * 校验报告。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 作为 {@code @Tool} 返回值时会被框架序列化为 JSON：
 * {@code {"valid":false,"errors":[{"rule":2,"path":"$.edges[5].target.cell",...}]}}。
 */
public record ValidationReport(boolean valid, List<ValidationError> errors) {

    public ValidationReport {
        errors = errors == null ? List.of() : List.copyOf(errors);
    }

    public static ValidationReport ok() {
        return new ValidationReport(true, List.of());
    }

    public static ValidationReport fail(List<ValidationError> errors) {
        return new ValidationReport(false, errors);
    }

    /**
     * 简要摘要，用于日志。
     */
    public String summary() {
        return valid ? "valid" : "invalid(" + errors.size() + ")";
    }
}
