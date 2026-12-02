package com.forcartech.ai.config;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.hook.modelcalllimit.ModelCallLimitHook;
import com.alibaba.cloud.ai.graph.agent.hook.skills.SkillsAgentHook;
import com.forcartech.ai.constant.PromptConstant;
import com.forcartech.ai.tools.SplitPlanGateTool;
import com.forcartech.ai.tools.SplitPlanTool;
import com.forcartech.common.core.split.gate.SplitPlanGate;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 拆分子 Agent 装配（照 {@code CircuitLayoutReactAgentConfig} 同构，服务 §2.5.1）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description
 * <ul>
 *   <li>bean 名 {@code circuitSplitReactAgent}；hooks = 专用 skill hook + 专用限额 hook；</li>
 *   <li>形参名 {@code circuitSplitSkillsHook} / {@code circuitSplitModelCallLimitHook} <b>逐字</b>
 *       与 bean 名一致，按名解析，避免 {@code ModelCallLimitHook} 同类歧义（S11 易错点）；</li>
 *   <li><b>G5 工具污染消除</b>：拆分专用工具 {@code SplitPlanTool}/{@code SplitPlanGateTool} 刻意<b>不标</b>
 *       {@code @Component}，在此<b>显式 new 并装配</b>。因此它们不会进入既有 layout/repair agent 的
 *       {@code List<BaseTool>}，也不会把图校验器混进拆分 agent。</li>
 * </ul>
 */
@Configuration
@RequiredArgsConstructor
public class CircuitSplitReactAgentConfig {

    /** G1–G6 唯一实现（双入口共用），供装配 {@link SplitPlanGateTool} */
    private final SplitPlanGate splitPlanGate;

    /**
     * 拆分子 Agent（原始计划产出；同步调用，超时由 {@code AiPlanPlanner} 强制）。
     *
     * @param openAiChatModel                spring-ai 自动装配模型
     * @param circuitSplitSkillsHook         专用 skill hook（bean 名逐字同名）
     * @param circuitSplitModelCallLimitHook 专用限额 hook（bean 名逐字同名，唯一）
     * @return 拆分子 Agent
     */
    @Bean
    public ReactAgent circuitSplitReactAgent(ChatModel openAiChatModel,
                                             SkillsAgentHook circuitSplitSkillsHook,
                                             ModelCallLimitHook circuitSplitModelCallLimitHook) {
        return ReactAgent.builder()
                .name("circuit-split-agent")
                .hooks(circuitSplitSkillsHook, circuitSplitModelCallLimitHook)
                .model(openAiChatModel)
                // 只挂拆分专用工具（显式构造，不依赖 @Component 扫描）
                .methodTools(new SplitPlanTool(), new SplitPlanGateTool(splitPlanGate))
                .systemPrompt(PromptConstant.CIRCUIT_SPLIT_AGENT_SYSTEM_PROMPT)
                .build();
    }
}
