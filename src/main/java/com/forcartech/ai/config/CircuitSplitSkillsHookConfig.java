package com.forcartech.ai.config;

import com.alibaba.cloud.ai.graph.agent.hook.modelcalllimit.ModelCallLimitHook;
import com.alibaba.cloud.ai.graph.agent.hook.skills.SkillsAgentHook;
import com.alibaba.cloud.ai.graph.skills.registry.SkillRegistry;
import com.alibaba.cloud.ai.graph.skills.registry.classpath.ClasspathSkillRegistry;
import com.forcartech.common.config.CircuitSplitProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 拆分子 Agent 的技能 hook 与限额 hook（服务 §2.5.2，S11）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 新建独立 config（<b>不改</b> {@code CircuitLayoutSkillsHookConfig}）。
 * <b>限额 bean 命名唯一</b>（{@code circuitSplitModelCallLimitHook}），避免与既有单例
 * {@code modelCallLimitHook} 同类歧义：既有 agent 按「形参名 == bean 名」解析，不受影响。
 */
@Configuration
@RequiredArgsConstructor
public class CircuitSplitSkillsHookConfig {

    private final CircuitSplitProperties circuitSplitProperties;

    /**
     * 技能 hook：扫描 classpath 下 {@code skills} 目录（含 {@code circuit-split-skill}）。
     *
     * @return 技能 hook
     */
    @Bean
    public SkillsAgentHook circuitSplitSkillsHook() {
        SkillRegistry registry = ClasspathSkillRegistry.builder()
                .classpathPath("skills")
                .build();

        return SkillsAgentHook.builder()
                .skillRegistry(registry)
                .build();
    }

    /**
     * 拆分子 Agent 专用限额 hook（限思考行动次数，S11）。
     *
     * @return 限额 hook（bean 名唯一，避免与既有 {@code modelCallLimitHook} 歧义）
     */
    @Bean
    public ModelCallLimitHook circuitSplitModelCallLimitHook() {
        return ModelCallLimitHook.builder()
                .runLimit(circuitSplitProperties.getAi().getModelRunLimit())
                //END 优雅结束；ERROR 会抛异常
                .exitBehavior(ModelCallLimitHook.ExitBehavior.END)
                .build();
    }
}
