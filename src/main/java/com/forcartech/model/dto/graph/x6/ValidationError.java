package com.forcartech.model.dto.graph.x6;

/**
 * 校验错误。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 错误必须"可定位 + 可执行"：{@code path} 指向具体字段，
 * {@code expected} 给出期望值，模型才知道改哪里。
 * path 格式沿用设计文档的 {@code $.nodes[12].ports.items[0].pinNo}（数组下标记法）。
 */
public record ValidationError(int rule, String path, String msg, String expected) {

    public static ValidationError of(int rule, String path, String msg) {
        return new ValidationError(rule, path, msg, null);
    }

    public static ValidationError of(int rule, String path, String msg, String expected) {
        return new ValidationError(rule, path, msg, expected);
    }
}
