package com.forcartech.ai.config;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.hook.modelcalllimit.ModelCallLimitHook;
import com.forcartech.ai.constant.PromptConstant;
import com.forcartech.ai.tools.CircuitGraphJsonValidatorTool;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @author zyj
 * @date 2026/9/15 17:34
 * @description 电路修复agent
 */
@Configuration
@RequiredArgsConstructor
public class CircuitRepairReactAgentConfig {
    private final CircuitGraphJsonValidatorTool circuitGraphJsonValidatorTool;

    @Bean
    public ReactAgent circuitRepairReactAgent(ChatModel openAiChatModel, ModelCallLimitHook modelCallLimitHook) {
        return ReactAgent.builder()
                .name("circuit-repair-agent")
                .hooks(modelCallLimitHook)
                .model(openAiChatModel)
                .methodTools(circuitGraphJsonValidatorTool)
                .systemPrompt(PromptConstant.CIRCUIT_REPAIR_AGENT_SYSTEM_PROMPT)
                .build();
    }
}
