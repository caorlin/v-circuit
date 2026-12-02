package com.forcartech.common.core.split.plan;

import com.forcartech.common.core.split.gate.GateReport;

/**
 * 模型产出抽象（服务 §3.1、S2/S11）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 本轮唯一「可被跑偏」的接口：真实现 {@code ReactAgentPlanProducer} 包 ReactAgent；
 * <b>测试一律注入假实现</b>（fake/stub），从而 {@code mvn test} 无任何真实模型调用、不依赖外网。
 */
public interface ModelPlanProducer {

    /**
     * 让模型产出初版分组计划。
     *
     * @param digestJson 语义摘要 JSON（禁整图）
     * @param intent     自然语言诉求（可空）
     * @return 模型原始计划 JSON（允许带围栏/寒暄）
     */
    String propose(String digestJson, String intent);

    /**
     * 带错误清单回修。
     *
     * @param currentPlanJson 当前被采纳的计划 JSON
     * @param report          闸门报告
     * @return 候选计划 JSON
     */
    String repair(String currentPlanJson, GateReport report);
}
