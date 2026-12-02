package com.forcartech.common.core.layout;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * 视觉判定结果（设计文档 §3.8.1）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 结构化输出，便于转成补丁；issues 为空表示未发现差异。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VisualReview(Integer score, List<VisualIssue> issues) {

    /**
     * 单条视觉问题。
     *
     * @param type  问题类型：overlap / edge_cross / misalign / missing / other
     * @param cells 相关节点 id
     * @param edges 相关边 id
     * @param hint  人可读描述
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record VisualIssue(String type, List<String> cells, List<String> edges, String hint) {

        public List<String> cells() {
            return cells == null ? List.of() : cells;
        }

        public List<String> edges() {
            return edges == null ? List.of() : edges;
        }
    }

    public VisualReview {
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    public boolean hasIssues() {
        return !issues.isEmpty();
    }

    public static VisualReview empty() {
        return new VisualReview(null, List.of());
    }
}
