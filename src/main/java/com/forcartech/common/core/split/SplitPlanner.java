package com.forcartech.common.core.split;

import com.forcartech.common.core.split.model.SplitPlan;
import com.forcartech.model.dto.circuit.diagram.SplitPlanRequest;
import com.forcartech.model.enums.SplitStrategyEnum;

/**
 * L1 计划器接口（策略可插拔）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description <b>分层铁律</b>：任何策略（含未来 AI 计划）都只实现这一个接口，
 * 产出中不含任何坐标/几何字段 —— 切图几何只在 {@link CircuitGraphCutter} 一处。
 * <p>未来新增策略（M2/M3）只需：① 实现本接口；② 在 {@link SplitStrategyEnum} 加枚举值；
 * ③ 在 L3 分派处加一行映射 —— 不动 L0/L2。
 */
public interface SplitPlanner {

    /**
     * 本 Planner 负责的策略；L3 按 strategy 分派。
     */
    SplitStrategyEnum strategy();

    /**
     * 只读规划：入参是父图的中立模型，出参是「分几组、每组装什么 id」。
     *
     * @param graph   L0 中立模型
     * @param request 前端请求（rules / trace / semanticStrategy）
     * @return 分组草案
     */
    SplitPlan plan(SplitGraph graph, SplitPlanRequest request);
}
