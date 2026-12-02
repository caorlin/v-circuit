package com.forcartech.ai.producer;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.forcartech.common.config.CircuitSplitProperties;
import com.forcartech.common.core.split.SplitPlanSelfReview;
import com.forcartech.common.core.split.gate.GateReport;
import com.forcartech.common.core.split.plan.ModelPlanProducer;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.stereotype.Component;

/**
 * {@link ModelPlanProducer} 真实现：包 {@code circuitSplitReactAgent}（服务 §2.5、S2/S11）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 同步调用 {@code circuitSplitReactAgent.call(prompt)}；<b>超时由
 * {@code AiPlanPlanner} 统一强制</b>（{@code FutureTask.get(timeout)}，可确定性测试，见回传说明）。
 * 仅在无任何测试加载本类（桩实现取代）时使用真实模型；密钥只来自 Spring 配置，绝不落日志（§10.4）。
 */
@Slf4j
@Component
public class ReactAgentPlanProducer implements ModelPlanProducer {

    private final ReactAgent circuitSplitReactAgent;
    private final CircuitSplitProperties properties;

    /**
     * 构造注入。
     *
     * @param circuitSplitReactAgent 拆分子 Agent（bean 名 {@code circuitSplitReactAgent}）
     * @param properties             拆分配置
     */
    public ReactAgentPlanProducer(ReactAgent circuitSplitReactAgent, CircuitSplitProperties properties) {
        this.circuitSplitReactAgent = circuitSplitReactAgent;
        this.properties = properties;
    }

    @Override
    public String propose(String digestJson, String intent) {
        String header = (intent == null || intent.isBlank()) ? "" : ("用户诉求：" + intent + "\n");
        String prompt = header + "整车电路语义摘要（JSON）：\n" + digestJson + "\n请按技能产出分组计划 JSON。";
        return call(prompt);
    }

    @Override
    public String repair(String currentPlanJson, GateReport report) {
        return call(SplitPlanSelfReview.buildRepairPrompt(currentPlanJson, report));
    }

    /**
     * 单轮同步调用；失败抛 {@code BusinessException}（不新增异常类型），由编排层降级。
     */
    private String call(String prompt) {
        try {
            AssistantMessage message = circuitSplitReactAgent.call(prompt);
            return message == null ? null : message.getText();
        } catch (Exception e) {
            log.error("拆分子 Agent 调用失败（runLimit={}）：{}",
                    properties.getAi().getModelRunLimit(), e.getMessage());
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "模型不可用");
        }
    }
}
