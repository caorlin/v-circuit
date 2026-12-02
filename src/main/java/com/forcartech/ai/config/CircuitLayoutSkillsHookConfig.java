package com.forcartech.ai.config;

import com.alibaba.cloud.ai.graph.agent.hook.modelcalllimit.ModelCallLimitHook;
import com.alibaba.cloud.ai.graph.agent.hook.skills.SkillsAgentHook;
import com.alibaba.cloud.ai.graph.skills.registry.SkillRegistry;
import com.alibaba.cloud.ai.graph.skills.registry.classpath.ClasspathSkillRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @author zyj
 * @date 2026/7/27 16:06
 * @description
 */
@Configuration
public class CircuitLayoutSkillsHookConfig {

    @Bean
    public SkillsAgentHook circuitLayoutSkillsHook() {
        SkillRegistry registry = ClasspathSkillRegistry.builder()
                .classpathPath("skills")
                .build();

        return SkillsAgentHook.builder()
                .skillRegistry(registry)
                .build();
    }

    @Bean
    public ModelCallLimitHook modelCallLimitHook() {
        return ModelCallLimitHook.builder()
                //思考行动的次数限制。
                .runLimit(10)
                //END 优雅结束；ERROR 会抛异常
                .exitBehavior(ModelCallLimitHook.ExitBehavior.END)
                .build();
    }
}
