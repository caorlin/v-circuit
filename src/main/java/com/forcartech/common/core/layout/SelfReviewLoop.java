package com.forcartech.common.core.layout;

import com.forcartech.ai.tools.CircuitGraphJsonValidatorTool;
import com.forcartech.model.dto.graph.x6.ValidationError;
import com.forcartech.model.dto.graph.x6.ValidationReport;
import com.forcartech.model.dto.graph.x6.X6Graph;
import com.forcartech.model.dto.graph.x6.X6JsonCodec;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

/**
 * 自审自修循环（设计文档 §3.5）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description
 * <p>两阶段共用一个轮次预算：
 * <ul>
 *   <li><b>阶段一 · 结构修复</b>：允许拓扑变更，收敛判据是 {@code errors.size()} <b>严格递减</b>；</li>
 *   <li><b>阶段二 · 排版优化</b>（可选，默认关闭）：锁定拓扑指纹，判据是 {@code score()} <b>严格递增</b>。</li>
 * </ul>
 * <p>四个断言缺一不可：能解析 → 拓扑未变（阶段二）→ 白名单 → 分数严格提升。
 * 连续 {@code maxNoImprove} 轮无采纳即熔断，避免无限自审（R-8）。
 * <p>本类不做 Spring 装配：由调用方在 {@code generateGraph} 中按需构造，
 * {@link RepairModel} 决定修复请求怎么发（裸 ChatModel 或 ReactAgent）。
 */
@Slf4j
public class SelfReviewLoop {

    /** 默认轮次预算（与 ModelCallLimitHook.runLimit 是两个独立概念：这里管"修复轮数"，那里管"单次调用的模型调用数"） */
    public static final int DEFAULT_MAX_ROUNDS = 3;

    /** 连续无提升熔断阈值 */
    public static final int DEFAULT_MAX_NO_IMPROVE = 2;

    /** 评分器满分（达到即无需再优化排版） */
    private static final int FULL_SCORE = 100;

    /** 日志中原始输出的最大截断长度 */
    private static final int MAX_SNIPPET_LENGTH = 300;

    /**
     * 修复模型调用（由调用方决定走裸 {@code ChatModel} 还是 ReactAgent）。
     *
     * @author zyj
     * @date 2026/9/15
     */
    @FunctionalInterface
    public interface RepairModel {

        /**
         * @param currentJson 当前已被采纳的 X6 JSON（模型需要它才能做"最小改动"）
         * @param report      本轮校验报告；阶段二为 {@link ValidationReport#ok()}，表示只做排版优化
         * @return 模型返回的候选 JSON（允许带围栏/寒暄，循环内部走容错解析）
         */
        String repair(String currentJson, ValidationReport report);
    }

    /**
     * 视觉排版顾问（设计文档 §3.8）。
     *
     * @author zyj
     * @date 2026/9/15
     * @description 只在**阶段二**被调用：把「与参考图对比得到的排版差异」转成 rule=8 的建议，
     * 经 {@link #buildRepairPrompt} 注入修复提示词；最终是否采纳仍由 {@link LayoutScorer} 裁定。
     * <p>返回空列表有两种含义：确实没发现问题，或能力不可用（无 Chrome / 无视觉模型）。
     * 两者都意味着「没有可优化的目标」，循环据此提前收敛，不再空跑修复轮。
     */
    @FunctionalInterface
    public interface LayoutAdvisor {

        /** 视觉建议的规则号（设计文档 §3.2.2 为几何/排版预留） */
        int RULE_VISUAL = 8;

        /**
         * @param currentJson 当前已被采纳的 X6 JSON
         * @return 排版改进建议；无建议时返回空列表
         */
        List<ValidationError> advise(String currentJson);
    }

    /**
     * 循环配置。
     *
     * @param maxRounds      总轮次预算（两阶段共用）
     * @param maxNoImprove   连续无采纳轮次的熔断阈值
     * @param optimizeLayout 校验通过后是否继续做排版优化（默认 false，省 token）
     */
    public record Config(int maxRounds, int maxNoImprove, boolean optimizeLayout) {

        public static Config defaults() {
            return new Config(DEFAULT_MAX_ROUNDS, DEFAULT_MAX_NO_IMPROVE, false);
        }

        public Config {
            maxRounds = maxRounds <= 0 ? DEFAULT_MAX_ROUNDS : maxRounds;
            maxNoImprove = maxNoImprove <= 0 ? DEFAULT_MAX_NO_IMPROVE : maxNoImprove;
        }
    }

    /**
     * 循环结果。
     *
     * @param graph      最终采纳的图（解析失败时为 null）
     * @param json       最终采纳图的 JSON
     * @param valid      最终校验是否通过（最终闸门的依据）
     * @param score      最终得分
     * @param rounds     实际消耗轮次
     * @param adopted    被采纳的修复轮数
     * @param errors     最终校验错误清单，可回喂前端/日志
     * @param stopReason 收敛原因：valid / maxRounds / noImprovement / parseFailed
     */
    public record Result(X6Graph graph, String json, boolean valid, int score, int rounds, int adopted,
                         List<ValidationError> errors, String stopReason) {

        public static Result parseFailed() {
            return new Result(null, null, false, 0, 0, 0,
                    List.of(ValidationError.of(0, "$", "无法解析为 JSON")), "parseFailed");
        }
    }

    private final CircuitGraphJsonValidatorTool validator;
    private final LayoutScorer scorer;
    private final X6JsonCodec codec;
    /** 视觉排版顾问；为 null 时阶段二退化为"盲"排版优化（不注入任何视觉建议） */
    private final LayoutAdvisor layoutAdvisor;

    public SelfReviewLoop(CircuitGraphJsonValidatorTool validator, LayoutScorer scorer, X6JsonCodec codec) {
        this(validator, scorer, codec, null);
    }

    public SelfReviewLoop(CircuitGraphJsonValidatorTool validator, LayoutScorer scorer, X6JsonCodec codec,
                          LayoutAdvisor layoutAdvisor) {
        this.validator = validator;
        this.scorer = scorer;
        this.codec = codec == null ? X6JsonCodec.defaults() : codec;
        this.layoutAdvisor = layoutAdvisor;
    }

    /**
     * 按默认配置跑一轮自审。
     */
    public Result run(String rawJson, RepairModel repairModel) {
        return run(rawJson, repairModel, Config.defaults());
    }

    /**
     * 执行自审自修循环。
     *
     * @param rawJson     模型初版输出（允许带围栏）
     * @param repairModel 修复调用；为 null 时只做校验与评分，不进入修复轮
     * @param config      轮次与熔断配置
     * @return 最终结果，永不为 null（解析失败返回 {@link Result#parseFailed()}）
     */
    public Result run(String rawJson, RepairModel repairModel, Config config) {
        X6Graph current = codec.parseLenient(rawJson).orElse(null);
        if (current == null) {
            //必须打印原始输出片段：模型被限流时正文是一条几十字符的提示语，
            //不打印就只剩「解析失败」，无法区分是模型没出图还是格式跑偏
            log.warn("自审循环终止：初版输出无法解析为 X6 JSON,rawSnippet={}", snippet(rawJson));
            return Result.parseFailed();
        }
        Config cfg = config == null ? Config.defaults() : config;

        String currentJson = codec.toJson(current);
        ValidationReport report = validator.validate(currentJson);
        int bestScore = scorer.score(current);
        GraphFingerprint base = GraphFingerprint.of(current);
        int errorCount = report.errors().size();
        int rounds = 0;
        int adopted = 0;
        int noImprove = 0;
        String stopReason = report.valid() ? "valid" : "maxRounds";

        if (repairModel == null) {
            return new Result(current, currentJson, report.valid(), bestScore, 0, 0, report.errors(), stopReason);
        }

        while (rounds < cfg.maxRounds()) {
            boolean structuralPhase = !report.valid();
            if (!structuralPhase && (!cfg.optimizeLayout() || bestScore >= FULL_SCORE)) {
                stopReason = "valid";
                break;
            }
            if (noImprove >= cfg.maxNoImprove()) {
                stopReason = "noImprovement";
                break;
            }

            // 阶段二：先问视觉顾问。若顾问在线且没发现排版问题，就没有可优化的目标 —— 直接收敛，不再空跑修复轮
            ValidationReport repairReport = report;
            if (!structuralPhase && layoutAdvisor != null) {
                List<ValidationError> advice = layoutAdvisor.advise(currentJson);
                if (advice.isEmpty()) {
                    stopReason = "valid";
                    log.info("自审：视觉判定未发现排版问题，结束排版优化，score={}", bestScore);
                    break;
                }
                repairReport = new ValidationReport(true, advice);
                log.info("自审：视觉判定给出 {} 条排版建议，进入排版优化轮", advice.size());
            }

            rounds++;
            String fixed = repairModel.repair(currentJson, repairReport);
            // 断言 0：候选能解析
            X6Graph candidate = codec.parseLenient(fixed).orElse(null);
            if (candidate == null) {
                noImprove++;
                log.warn("自审第 {} 轮候选无法解析，跳过", rounds);
                continue;
            }

            if (structuralPhase) {
                // 阶段一：允许拓扑变更，errors 必须严格递减
                String candidateJson = codec.toJson(candidate);
                ValidationReport candidateReport = validator.validate(candidateJson);
                int candidateErrors = candidateReport.errors().size();
                if (candidateErrors >= errorCount) {
                    noImprove++;
                    log.info("自审第 {} 轮未减少错误（{} -> {}），不采纳", rounds, errorCount, candidateErrors);
                    continue;
                }
                current = candidate;
                currentJson = candidateJson;
                report = candidateReport;
                errorCount = candidateErrors;
                base = GraphFingerprint.of(candidate);
                bestScore = scorer.score(candidate);
                adopted++;
                noImprove = 0;
                log.info("自审第 {} 轮采纳（结构修复）：errors={}，score={}", rounds, errorCount, bestScore);
            } else {
                // 阶段二：拓扑锁定 + 白名单 + 分数严格提升
                if (!GraphFingerprint.of(candidate).sameTopology(base)) {
                    noImprove++;
                    log.info("自审第 {} 轮被拒：拓扑发生变化", rounds);
                    continue;
                }
                LayoutDiff.Result diff = LayoutDiff.diff(current, candidate);
                if (!diff.styleOnly()) {
                    noImprove++;
                    log.info("自审第 {} 轮被拒：{}", rounds, diff.reason());
                    continue;
                }
                int candidateScore = scorer.score(candidate);
                if (candidateScore <= bestScore) {
                    noImprove++;
                    log.info("自审第 {} 轮未提升分数（{} -> {}），不采纳", rounds, bestScore, candidateScore);
                    continue;
                }
                current = candidate;
                currentJson = codec.toJson(candidate);
                bestScore = candidateScore;
                adopted++;
                noImprove = 0;
                log.info("自审第 {} 轮采纳（排版优化）：score={}", rounds, bestScore);
            }
        }

        // 收敛后统一以最终采纳版本重算一次，保证返回的报告/分数与 json 一致
        currentJson = codec.toJson(current);
        report = validator.validate(currentJson);
        bestScore = scorer.score(current);
        if (report.valid()) {
            stopReason = "valid";
        }
        log.info("自审循环结束：rounds={}，adopted={}，valid={}，score={}，stopReason={}",
                rounds, adopted, report.valid(), bestScore, stopReason);
        return new Result(current, currentJson, report.valid(), bestScore, rounds, adopted, report.errors(), stopReason);
    }

    /**
     * 压缩空白后截取片段用于日志，避免超长原始输出刷屏。
     */
    private static String snippet(String raw) {
        if (raw == null) {
            return "null";
        }
        String text = raw.replaceAll("\\s+", " ").trim();
        if (text.length() <= MAX_SNIPPET_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_SNIPPET_LENGTH) + "…(totalLen=" + raw.length() + ")";
    }

    /**
     * 本轮是否「纯排版优化」：无错误清单（阶段二无顾问时），或错误清单全部来自视觉顾问（rule=8）。
     */
    private static boolean isLayoutOptimization(ValidationReport report) {
        if (report == null) {
            return false;
        }
        if (report.errors().isEmpty()) {
            return true;
        }
        for (ValidationError error : report.errors()) {
            if (error.rule() != LayoutAdvisor.RULE_VISUAL) {
                return false;
            }
        }
        return true;
    }

    /**
     * 默认修复提示词：只给"错误清单 + 最小改动约束"，禁止改拓扑字段（设计文档 §3.5.3）。
     *
     * <p>注意：仍会把当前 JSON 一并放入提示词——修复调用多为单轮无状态调用，不给原文模型无法做最小改动。
     * 若调用方自己维护会话上下文，可不用本方法，直接在 {@link RepairModel} 里只发错误清单。
     */
    public static String buildRepairPrompt(String currentJson, ValidationReport report) {
        boolean layoutOnly = isLayoutOptimization(report);
        StringBuilder sb = new StringBuilder();
        if (layoutOnly) {
            sb.append("下面是一份 AntV X6 电路图 JSON，结构已合规，但**排版**与参考样式仍有差距。请只调整排版，然后输出完整 JSON。\n");
            sb.append("""
                    硬性约束（违反即作废）：
                    1. 禁止修改 nodes[].id、nodes[].shape；
                    2. 禁止修改 nodes[].ports.items[].id / group / pinNo；
                    3. 禁止修改 edges[].source / edges[].target / edges[].cell / edges[].port；
                    4. 只允许调整 nodes[].position 与 edges[].labels / attrs；
                    5. 节点数量、边的数量与连接关系必须完全不变。
                    """);
            sb.append("""
                    排版目标（按优先级）：
                    1. 电源区（fuse-box）排在最上方，接地区（circuit-ground）排在最下方，控制器/信号居中；
                    2. 导线尽量不重合、不交叉：上下相邻的节点之间避免出现走线完全重叠的连线；
                    3. 端点尽量对齐到同一列或同一行，节点之间不要重叠。
                    """);
        } else {
            sb.append("下面是一份 AntV X6 电路图 JSON，校验未通过。请做**最小改动**修复，然后只输出修复后的完整 JSON。\n");
            sb.append("""
                    硬性约束（违反即作废）：
                    1. 禁止修改 nodes[].id、nodes[].shape；
                    2. 禁止修改 nodes[].ports.items[].id / group / pinNo；
                    3. 禁止修改 edges[].source / edges[].target / edges[].cell / edges[].port；
                    4. 只允许调整 nodes[].position、edges[].labels、edges[].attrs；
                    5. 不要重排、不要重写整图，只针对下面的错误逐条修。
                    """);
        }
        sb.append(layoutOnly ? "\n需要改善的排版问题（rule / path / msg / expected）：\n"
                : "\n需要修复的错误（rule / path / msg / expected）：\n");
        if (report == null || report.errors().isEmpty()) {
            sb.append("- （无错误清单：本轮只做排版优化，保持拓扑不变，改善对齐与聚拢）\n");
        } else {
            for (ValidationError error : report.errors()) {
                sb.append("- rule=").append(error.rule())
                        .append(" path=").append(error.path())
                        .append(" msg=").append(error.msg());
                if (error.expected() != null) {
                    sb.append(" expected=").append(error.expected());
                }
                sb.append('\n');
            }
        }
        sb.append("\n当前 JSON：\n").append(currentJson);
        return sb.toString();
    }
}
