package com.forcartech.common.core.split;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * L1 语义补充载体（R7，<b>只读、不可变</b>）：{@code edgeId → moduleCode}、{@code edgeId → harnessName}。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 承载 L3 回查 {@code circuit_wires} 产出的<b>补充映射</b>，喂给 {@link SemanticClusterPlanner}
 * 的 {@code module}/{@code harness} 键。{@code module}/{@code harness} 取值优先级：
 * <b>边 {@code data.*} &gt; 本补充表 &gt; 无</b>。
 * <p><b>待「图元 ↔ 清单项」映射问题解决后由 L3 填充</b>（见
 * {@code docs/split/M2-拆分功能-架构设计.md §5.5 与 §12 Q2}）——本轮实测「图边 → {@code circuit_wires} 行」
 * 的 join 在真实主图上 0/57 命中（非线束边无 {@code wireNo}、命名体系不一致），故本轮<b>只交付载体 +
 * 优先级链 + 空表等价 M1</b>，真实打通另开小任务。本类是那个<b>预留注入点</b>，不是死代码。
 * <p>{@link #empty()} 下 {@link #moduleCodeOf} / {@link #harnessNameOf} 恒返回 {@code null}，
 * 故未注入补充表的全部路径行为与 M1 <b>逐字节一致</b>（I10 硬判据）。
 */
public final class SplitSemanticSupplement {

    private static final SplitSemanticSupplement EMPTY =
            new SplitSemanticSupplement(Collections.emptyMap(), Collections.emptyMap());

    private final Map<String, String> moduleCodeByEdgeId;
    private final Map<String, String> harnessNameByEdgeId;

    private SplitSemanticSupplement(Map<String, String> moduleCodeByEdgeId,
                                    Map<String, String> harnessNameByEdgeId) {
        this.moduleCodeByEdgeId = Collections.unmodifiableMap(new LinkedHashMap<>(moduleCodeByEdgeId));
        this.harnessNameByEdgeId = Collections.unmodifiableMap(new LinkedHashMap<>(harnessNameByEdgeId));
    }

    /**
     * 空补充表：与 M1 行为完全一致。
     */
    public static SplitSemanticSupplement empty() {
        return EMPTY;
    }

    /**
     * 构造器入口。
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * 取边 id 对应的模块码。
     *
     * @param edgeId 边 id
     * @return 模块码；无映射返回 {@code null}
     */
    public String moduleCodeOf(String edgeId) {
        return edgeId == null ? null : moduleCodeByEdgeId.get(edgeId);
    }

    /**
     * 取边 id 对应的线束名（真线束名，来自 {@code circuit_pin_function.harness_name}）。
     *
     * @param edgeId 边 id
     * @return 线束名；无映射返回 {@code null}
     */
    public String harnessNameOf(String edgeId) {
        return edgeId == null ? null : harnessNameByEdgeId.get(edgeId);
    }

    /**
     * 是否空表（两张表都没映射）。
     */
    public boolean isEmpty() {
        return moduleCodeByEdgeId.isEmpty() && harnessNameByEdgeId.isEmpty();
    }

    /**
     * 不可变构造器（确定性：{@code LinkedHashMap} 保插入序；{@code null}/空值不落表）。
     */
    public static final class Builder {

        private final Map<String, String> moduleCodeByEdgeId = new LinkedHashMap<>();
        private final Map<String, String> harnessNameByEdgeId = new LinkedHashMap<>();

        private Builder() {
        }

        /**
         * 落一条 {@code edgeId → moduleCode} 映射（{@code edgeId}/值空则忽略）。
         */
        public Builder moduleCode(String edgeId, String moduleCode) {
            if (edgeId != null && !edgeId.isBlank() && moduleCode != null && !moduleCode.isBlank()) {
                moduleCodeByEdgeId.put(edgeId, moduleCode);
            }
            return this;
        }

        /**
         * 落一条 {@code edgeId → harnessName} 映射（{@code edgeId}/值空则忽略）。
         */
        public Builder harnessName(String edgeId, String harnessName) {
            if (edgeId != null && !edgeId.isBlank() && harnessName != null && !harnessName.isBlank()) {
                harnessNameByEdgeId.put(edgeId, harnessName);
            }
            return this;
        }

        /**
         * 构建不可变载体（空表返回 {@link #empty()} 单例）。
         */
        public SplitSemanticSupplement build() {
            if (moduleCodeByEdgeId.isEmpty() && harnessNameByEdgeId.isEmpty()) {
                return EMPTY;
            }
            return new SplitSemanticSupplement(moduleCodeByEdgeId, harnessNameByEdgeId);
        }
    }
}
