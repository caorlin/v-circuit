package com.forcartech.common.core.split.digest;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

/**
 * 语义摘要（服务 §2.1.1、S9，<b>禁整图入模</b>）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 只含 stats / components / units / powers / feeds / blocks / limits / reasons；
 * <b>绝不出现坐标、端口几何、整图 {@code cells}/{@code nodes} 原数组</b>，只出统计 + 编号 + 标签 + 样本。
 * @param stats      统计段
 * @param components 元件（不超限全量；超限只放样本）
 * @param units      回路单元（不超限全量；超限只放样本）
 * @param powers     电源（含供电轨）
 * @param feeds      供电束
 * @param blocks     分块表（仅超限时出现）
 * @param limits     工程预算（可审计，与 {@code provenance.params} 同源）
 * @param reasons    缺电源/缺线束等口径提示（≤3 条）
 */
public record SplitDigest(SplitDigestStats stats, List<SplitDigestComponent> components,
                          List<SplitDigestUnit> units, List<SplitDigestPower> powers,
                          List<SplitDigestFeed> feeds, List<SplitDigestBlock> blocks,
                          Map<String, Object> limits, List<String> reasons) {

    /**
     * 紧凑构造器：列表/映射兜底不可变。
     */
    public SplitDigest {
        components = components == null ? List.of() : List.copyOf(components);
        units = units == null ? List.of() : List.copyOf(units);
        powers = powers == null ? List.of() : List.copyOf(powers);
        feeds = feeds == null ? List.of() : List.copyOf(feeds);
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
        limits = limits == null ? Map.of() : Map.copyOf(limits);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }

    /**
     * 序列化为 JSON 字符串（喂给模型）。
     *
     * @param objectMapper Jackson 映射器
     * @return JSON 字符串
     */
    public String toJson(ObjectMapper objectMapper) {
        try {
            return objectMapper.writeValueAsString(this);
        } catch (Exception e) {
            throw new IllegalStateException("拆分摘要序列化失败", e);
        }
    }
}
