package com.forcartech.ai.tools;

import com.forcartech.common.core.split.SeedExpander;
import com.forcartech.common.core.split.SplitPlanJsonParser;
import com.forcartech.common.core.split.gate.GateReport;
import com.forcartech.common.core.split.gate.SplitPlanDraft;
import com.forcartech.common.core.split.gate.SplitPlanGate;
import com.forcartech.common.core.split.gate.SplitPlanGateContext;
import com.forcartech.common.core.split.gate.SplitPlanGateContextHolder;
import com.forcartech.common.core.split.model.AiPlanDraft;
import com.forcartech.model.dto.graph.x6.ValidationError;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;

/**
 * 拆分计划闸门 · <b>双入口</b>（服务 §2.3.3、S8）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description
 * <ul>
 *   <li>① 代码闸门 —— {@link #validate(SplitPlanDraft, SplitPlanGateContext)}：落库/装配前直接调用，不依赖模型自觉；</li>
 *   <li>② Agent 工具 —— {@link #validateSplitPlan(String, ToolContext)}：让模型有机会自修（从 ThreadLocal 取上下文）。</li>
 * </ul>
 * <b>两入口共用 {@link SplitPlanGate#validate}（G1–G6 一份实现）</b>，杜绝「工具一份、闸门又一份」漂移。
 * <p><b>G5</b>：刻意<b>不标</b> {@code @Component}（否则污染既有 layout/repair agent 的工具集）；
 * 由 {@code CircuitSplitReactAgentConfig} 显式装配。
 */
public class SplitPlanGateTool implements BaseTool {

    private final SplitPlanGate gate;
    private final SeedExpander expander = new SeedExpander();

    /**
     * 构造注入闸门（G1–G6 唯一实现）。
     */
    public SplitPlanGateTool(SplitPlanGate gate) {
        this.gate = gate;
    }

    /**
     * 入口①：代码闸门（展开后计划 + 上下文）。
     */
    public GateReport validate(SplitPlanDraft draft, SplitPlanGateContext ctx) {
        return gate.validate(draft, ctx);
    }

    @Tool(name = "validateSplitPlan",
            description = """
                    校验拆分计划 JSON 是否合规（G1–G6），返回含错误清单的报告。
                    返回格式：{"valid":true/false,"violations":[{"rule":N,"path":"$.parts[i]","msg":"...","expected":"..."}]}
                    当 valid=false 时，请按 violations[].path 定位并最小改动后重新提交校验。
                    """)
    public GateReport validateSplitPlan(
            @ToolParam(description = "拆分计划 JSON 字符串（parts[].seeds 三类种子）") String planJson,
            ToolContext context) {
        SplitPlanGateContext ctx = SplitPlanGateContextHolder.current();
        if (ctx == null || ctx.graph() == null) {
            return GateReport.ok();
        }
        AiPlanDraft draft;
        try {
            draft = SplitPlanJsonParser.parseLenient(planJson);
        } catch (IllegalArgumentException e) {
            return GateReport.fail(List.of(ValidationError.of(0, "$", "无法解析为 JSON 计划")));
        }
        SeedExpander.ExpandResult expand = expander.expand(draft, ctx.graph());
        return gate.validate(SplitPlanDraft.of(expand.parts()), ctx);
    }
}
