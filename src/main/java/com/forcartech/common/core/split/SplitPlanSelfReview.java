package com.forcartech.common.core.split;

import com.forcartech.common.core.split.gate.GateReport;
import com.forcartech.common.core.split.gate.SplitPlanDraft;
import com.forcartech.common.core.split.gate.SplitPlanGate;
import com.forcartech.common.core.split.gate.SplitPlanGateContext;
import com.forcartech.common.core.split.model.AiPlanDraft;
import com.forcartech.model.dto.graph.x6.ValidationError;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 计划级自审自修（复用 {@code SelfReviewLoop} 骨架，服务 §2.4、S8）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 结构性复用 {@code SelfReviewLoop} 四要素（轮次预算 / <b>严格递减才采纳</b> /
 * {@code maxNoImprove} 熔断 / {@code stopReason} 收敛原因），类型不强行复用（避免动 M1/M2 代码）。
 * <ul>
 *   <li>采纳判据：候选经闸门后违规项数 <b>严格递减</b> 才采纳；否则 {@code noImprove++}；</li>
 *   <li>熔断：连续 {@code maxNoImprove} 轮未采纳 → {@code stopReason="noImprovement"}；</li>
 *   <li>超 {@code maxRounds} 仍未过 → 返回 {@code valid=false} + 最后报告（L3 据此降级）；</li>
 *   <li>容错：候选无法解析 → {@code noImprove++}、跳过本轮（不污染 {@code errorCount}）。</li>
 * </ul>
 */
@Slf4j
@Component
public final class SplitPlanSelfReview {

    /** 默认轮次预算 */
    public static final int DEFAULT_MAX_ROUNDS = 3;
    /** 默认连续无提升熔断阈值 */
    public static final int DEFAULT_MAX_NO_IMPROVE = 2;

    /**
     * 循环配置（空/非法回默认）。
     *
     * @param maxRounds    总轮次预算
     * @param maxNoImprove 连续无采纳熔断阈值
     */
    public record Config(int maxRounds, int maxNoImprove) {

        /**
         * 紧凑构造器：非法回默认。
         */
        public Config {
            maxRounds = maxRounds <= 0 ? DEFAULT_MAX_ROUNDS : maxRounds;
            maxNoImprove = maxNoImprove <= 0 ? DEFAULT_MAX_NO_IMPROVE : maxNoImprove;
        }

        /**
         * 默认配置。
         */
        public static Config defaults() {
            return new Config(DEFAULT_MAX_ROUNDS, DEFAULT_MAX_NO_IMPROVE);
        }
    }

    /**
     * 修复模型调用（与 {@code SelfReviewLoop.RepairModel} 同构）。
     *
     * @author zyj
     * @date 2026/9/24
     */
    @FunctionalInterface
    public interface RepairModel {

        /**
         * @param currentPlanJson 当前已被采纳的计划 JSON
         * @param report          本轮闸门报告
         * @return 模型返回的候选计划 JSON（允许带围栏/寒暄）
         */
        String repair(String currentPlanJson, GateReport report);
    }

    /**
     * 自审结果。
     *
     * @param planJson    最终采纳的计划 JSON
     * @param valid       最终是否通过闸门
     * @param rounds      实际消耗轮次
     * @param adopted     被采纳的修复轮数
     * @param violations  最终违规清单
     * @param stopReason  收敛原因：valid / maxRounds / noImprovement / parseFailed
     */
    public record Result(String planJson, boolean valid, int rounds, int adopted,
                         List<ValidationError> violations, String stopReason) {
    }

    private final SplitPlanGate gate;
    private final SeedExpander expander;

    /**
     * 构造：注入闸门与展开器（Spring）。
     */
    public SplitPlanSelfReview(SplitPlanGate gate, SeedExpander expander) {
        this.gate = gate == null ? new SplitPlanGate() : gate;
        this.expander = expander == null ? new SeedExpander() : expander;
    }

    /**
     * 跑自审自修循环。
     *
     * @param rawPlanJson 模型初版输出（允许带围栏）
     * @param initial     初版解析结果（{@code null} → parseFailed）
     * @param ctx         闸门上下文（含父图）
     * @param repairModel 修复调用；为 null 时只做校验，不进入修复轮
     * @param config      轮次与熔断配置
     * @return 最终结果，永不为 null
     */
    public Result run(String rawPlanJson, AiPlanDraft initial, SplitPlanGateContext ctx,
                      RepairModel repairModel, Config config) {
        if (initial == null) {
            return new Result(rawPlanJson, false, 0, 0,
                    List.of(ValidationError.of(0, "$", "无法解析为 JSON 计划")), "parseFailed");
        }
        Config cfg = config == null ? Config.defaults() : config;
        String currentJson = rawPlanJson;
        AiPlanDraft currentDraft = initial;
        GateReport report = validateDraft(currentDraft, ctx);
        int errorCount = report.violationCount();
        int rounds = 0;
        int adopted = 0;
        int noImprove = 0;
        String stopReason = report.valid() ? "valid" : "maxRounds";

        if (repairModel == null) {
            return new Result(currentJson, report.valid(), rounds, adopted, report.violations(), stopReason);
        }

        while (rounds < cfg.maxRounds()) {
            if (report.valid()) {
                stopReason = "valid";
                break;
            }
            if (noImprove >= cfg.maxNoImprove()) {
                stopReason = "noImprovement";
                break;
            }
            rounds++;
            String candidateJson = repairModel.repair(currentJson, report);

            AiPlanDraft candidateDraft;
            try {
                candidateDraft = SplitPlanJsonParser.parseLenient(candidateJson);
            } catch (IllegalArgumentException e) {
                noImprove++;
                log.warn("拆分计划自审第 {} 轮候选无法解析，跳过本", rounds);
                continue;
            }
            GateReport candidateReport = validateDraft(candidateDraft, ctx);
            int candidateErrors = candidateReport.violationCount();
            if (candidateErrors < errorCount) {
                int previous = errorCount;
                currentJson = candidateJson;
                currentDraft = candidateDraft;
                report = candidateReport;
                errorCount = candidateErrors;
                adopted++;
                noImprove = 0;
                log.info("拆分计划自审第 {} 轮采纳：violations {} -> {}", rounds, previous, candidateErrors);
            } else {
                noImprove++;
                log.info("拆分计划自审第 {} 轮未递减（{} -> {}），不采纳", rounds, errorCount, candidateErrors);
            }
        }

        // 收敛后以最终采纳版本重算一次，保证 valid/violations 与 planJson 一致
        report = validateDraft(currentDraft, ctx);
        if (report.valid()) {
            stopReason = "valid";
        }
        log.info("拆分计划自审结束：rounds={}，adopted={}，valid={}，stopReason={}",
                rounds, adopted, report.valid(), stopReason);
        return new Result(currentJson, report.valid(), rounds, adopted, report.violations(), stopReason);
    }

    /**
     * 校验（展开 + 闸门），展开失败视为空计划。
     */
    private GateReport validateDraft(AiPlanDraft draft, SplitPlanGateContext ctx) {
        if (ctx == null || ctx.graph() == null) {
            return GateReport.ok();
        }
        SeedExpander.ExpandResult expand = expander.expand(draft, ctx.graph());
        return gate.validate(SplitPlanDraft.of(expand.parts()), ctx);
    }

    /**
     * 构造回修提示词（只给「错误清单 + 当前计划 JSON + 只改种子」约束，模型不接触坐标）。
     *
     * @param currentPlanJson 当前计划 JSON
     * @param report          闸门报告
     * @return 提示词
     */
    public static String buildRepairPrompt(String currentPlanJson, GateReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append("下面是一份电路图拆分计划 JSON，闸门校验未通过。请做**最小改动**修复后，只输出修复后的完整计划 JSON。\n");
        sb.append("""
                硬性约束（违反即作废）：
                1. 只允许改 parts[].name / parts[].seeds{keywords,nodeNos,units} / parts[].reason；
                2. 不要输出任何坐标/几何/端口，不要给 nodeIds/edgeIds；
                3. 组数 1..20；同一元件不得出现在两组；一个回路单元不得被劈到两组；
                4. 只针对下面错误逐条修，不要重写整份计划。
                """);
        sb.append("\n需要修复的错误（rule / path / msg / expected）：\n");
        if (report == null || report.violations().isEmpty()) {
            sb.append("- （无错误清单）\n");
        } else {
            for (ValidationError error : report.violations()) {
                sb.append("- rule=").append(error.rule())
                        .append(" path=").append(error.path())
                        .append(" msg=").append(error.msg());
                if (error.expected() != null) {
                    sb.append(" expected=").append(error.expected());
                }
                sb.append('\n');
            }
        }
        sb.append("\n当前计划 JSON：\n").append(currentPlanJson);
        return sb.toString();
    }
}
