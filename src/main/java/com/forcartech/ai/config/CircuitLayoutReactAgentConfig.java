package com.forcartech.ai.config;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.hook.modelcalllimit.ModelCallLimitHook;
import com.alibaba.cloud.ai.graph.agent.hook.skills.SkillsAgentHook;
import com.forcartech.ai.constant.PromptConstant;
import com.forcartech.ai.tools.BaseTool;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * @author zyj
 * @date 2026/7/27 16:12
 * @description
 */
@Configuration
@RequiredArgsConstructor
public class CircuitLayoutReactAgentConfig {
    private final List<BaseTool> baseTools;

    @Bean
    public ReactAgent circuitLayoutReactAgent(ChatModel openAiChatModel, SkillsAgentHook circuitLayoutSkillsHook, ModelCallLimitHook modelCallLimitHook) {
        return ReactAgent.builder()
                .name("circuit-layout-agent")
                .hooks(circuitLayoutSkillsHook, modelCallLimitHook)
                .model(openAiChatModel)
                .methodTools(baseTools.toArray())
                .systemPrompt(PromptConstant.CIRCUIT_LAYOUT_AGENT_SYSTEM_PROMPT)
                .build();
    }
}
