package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * AntV X6 边（导线）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 双色线会输出主边 + 副边两条边，属正常情况。
 * <p>{@code connector} 仅为兼容历史数据保留：副边曾用 {@code {"name":"rounded",...}}
 * 走圆角（该字段缺失时还会被规范化序列化静默丢弃）。现所有导线一律直角折线，
 * 引擎不再输出 connector。
 * <p>{@code vertices} 为<b>可选</b>的正交折点（{@link X6Position} 列表）：由后端
 * {@code OrthogonalRouter} 定稿后写入，前端 {@code router:'orth'} 会原样采用这些途经点，
 * 从而消除斜折、把线束分配到不同通道。字段缺失（AI 路径 / 历史数据）时前端行为与改动前一致。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6Edge(X6Terminal source, X6Terminal target, List<X6Label> labels, X6EdgeAttrs attrs,
                     X6Connector connector,
                     @JsonInclude(JsonInclude.Include.NON_NULL) List<X6Position> vertices) {

    /**
     * 兼容构造：不携带正交折点的旧调用点（{@code vertices} 缺省为 {@code null}）。
     */
    public X6Edge(X6Terminal source, X6Terminal target, List<X6Label> labels, X6EdgeAttrs attrs,
                  X6Connector connector) {
        this(source, target, labels, attrs, connector, null);
    }

    public List<X6Label> labels() {
        return labels == null ? List.of() : labels;
    }

    public List<X6Position> vertices() {
        return vertices == null ? List.of() : vertices;
    }
}
