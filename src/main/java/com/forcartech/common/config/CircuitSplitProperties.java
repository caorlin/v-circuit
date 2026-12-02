package com.forcartech.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 电路图拆分 · AI 计划层配置绑定（{@code circuit.split.*}，服务 §4、S9/S11）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 项目既有开关一律 {@code @Value}（如 {@code circuit.layout.deterministic}）；
 * 本轮字段多且嵌套，采纳 {@code @ConfigurationProperties} 更清晰。<b>默认值即安全默认</b>：
 * {@code planner=deterministic}、{@code shadow-mode=true} —— 主 {@code plan} 路径绝不因影子模式调用模型（S5）。
 * <p>绑定用法：{@code @Component + @ConfigurationProperties} 即可（{@code spring-boot-autoconfigure} 已在），
 * 不新增 Maven 依赖、不改主启动类。
 */
@Data
@Component
@ConfigurationProperties(prefix = "circuit.split")
public class CircuitSplitProperties {

    /** 主 plan 走确定性 planner（默认，影子模式也绝不触发模型） */
    public static final String PLANNER_DETERMINISTIC = "deterministic";
    /** 显式 opt-in：{@code strategy=AI_PLAN} 时主 plan 走 AI 计划（会调用模型） */
    public static final String PLANNER_AI = "ai";

    /**
     * 计划器档位：{@code deterministic}（默认）｜{@code ai}（显式 opt-in）。
     */
    private String planner = PLANNER_DETERMINISTIC;

    /**
     * AI 计划层参数（影子模式 / 自审轮次 / 摘要工程预算 / 超时 / 限额）。
     */
    private Ai ai = new Ai();

    /**
     * 是否显式启用 AI 计划器（{@code planner=ai}，大小写不敏感）。
     */
    public boolean isAiPlanner() {
        return planner != null && PLANNER_AI.equalsIgnoreCase(planner.trim());
    }

    /**
     * AI 计划层参数。
     *
     * @author zyj
     * @date 2026/9/24
     */
    @Data
    public static class Ai {

        /**
         * 影子模式（默认 true）：{@code /ai} 的 AI 计划只计算、只落 audit、放在 {@code shadowPlan} 里比对，
         * {@code groups} 仍是确定性 planner 结果（S4）。
         */
        private boolean shadowMode = true;

        /**
         * 闸门未过时的回修轮数（S8）。
         */
        private int maxRounds = 3;

        /**
         * 连续无提升熔断阈值（S8）。
         */
        private int maxNoImprove = 2;

        /**
         * 摘要节点上限；{@code 0} = 由历史图规模分布推导（p75，见 §2.1.3，S9）。
         */
        private int digestMaxNodes = 0;

        /**
         * 无历史数据时的回退上限（S9）。
         */
        private int digestMaxNodesDefault = 1200;

        /**
         * 工程预算：摘要里元件样本条数上限。
         */
        private int digestSampleComponents = 20;

        /**
         * 工程预算：每个单元的线号样本条数上限。
         */
        private int digestSampleWires = 5;

        /**
         * 工程预算：超限时单元样本条数上限。
         */
        private int digestSampleUnits = 20;

        /**
         * 工程预算：一级分块阈值（块内节点数超过它才二级分块）。
         */
        private int digestBlockSize = 400;

        /**
         * {@code /ai} 同步调用超时毫秒（超时即降级返回，S11）。
         * <p>2026-09-24 由 45s 放宽到 120s：deepseek-flash 默认 effort=high 时单次推理可达数分钟，
         * 45s 必超时；配合 {@code spring.ai.openai.chat.options.reasoning-effort: low} 双保险。</p>
         */
        private long timeoutMs = 120_000L;

        /**
         * {@code ModelCallLimitHook.runLimit}（思考行动次数上限，S11）。
         */
        private int modelRunLimit = 6;
    }
}
