package com.forcartech.common.core.split;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.forcartech.common.config.CircuitSplitProperties;
import com.forcartech.common.core.split.digest.SplitDigest;
import com.forcartech.common.core.split.digest.SplitDigestBuilder;
import com.forcartech.common.core.split.digest.SplitDigestLimits;
import com.forcartech.common.core.split.digest.SplitDigestLimitsResolver;
import com.forcartech.common.core.split.gate.GateReport;
import com.forcartech.common.core.split.gate.SplitPlanGateContext;
import com.forcartech.common.core.split.gate.SplitPlanGateContextHolder;
import com.forcartech.common.core.split.model.AiPlanDraft;
import com.forcartech.common.core.split.model.AiPlanResult;
import com.forcartech.common.core.split.model.SplitContainerConflict;
import com.forcartech.common.core.split.model.SplitGroupDraft;
import com.forcartech.common.core.split.model.SplitPlan;
import com.forcartech.common.core.split.plan.ModelPlanProducer;
import com.forcartech.model.dto.circuit.diagram.AiSplitPlanRequest;
import com.forcartech.model.dto.graph.x6.ValidationError;
import com.forcartech.model.vo.circuit.GateReportVO;
import com.forcartech.model.vo.circuit.ProvenanceVO;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * AI 计划编排器（服务 §2.0、§5.3，S2/S9/S11）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 摘要 → 模型（同步 + 可配超时）→ 自审（闸门 G1–G6，严格递减）→ 种子展开 → 降级。
 * <b>纯内存、零 DB</b>（历史图规模由 L3 注入；当前恒走 {@code default (no history)} 回退）。
 * <ul>
 *   <li>模型不可用 / 超时 / 输出不可解析 → {@code degraded=true} + {@code degradeReason}；</li>
 *   <li>闸门超轮次未过 → {@code degraded=true} + 最后报告进 {@code provenance.lastGateReport}；</li>
 *   <li>超时由本类 {@code FutureTask.get(timeout)} 强制（<b>不依赖底层 HTTP client</b>，可确定性测试）。</li>
 * </ul>
 */
@Slf4j
@Component
public final class AiPlanPlanner {

    /** 摘要/展开结果序列化（工程内部用；与 Spring 容器解耦，保证纯单测可跑） */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** {@code provenance.params.unitIdScheme} */
    private static final String UNIT_ID_SCHEME = "U{1..n}";
    /** 组级解释条数上限 */
    private static final int MAX_EXPLANATION = 20;

    private final ModelPlanProducer producer;
    private final SplitDigestBuilder digestBuilder;
    private final SeedExpander seedExpander;
    private final SplitPlanSelfReview selfReview;
    private final CircuitSplitProperties properties;
    private final String modelName;
    private final ExecutorService executor;

    /**
     * 构造注入（Spring）。
     *
     * @param producer     模型产出（真实现包 ReactAgent；测试注入假实现）
     * @param digestBuilder 摘要构建
     * @param seedExpander  种子展开
     * @param selfReview    计划级自审
     * @param properties    配置（超时/轮次/摘要预算）
     * @param modelName     模型标识（注入自 {@code spring.ai.openai.chat.options.model}，<b>不含密钥</b>）
     */
    public AiPlanPlanner(ModelPlanProducer producer,
                         SplitDigestBuilder digestBuilder,
                         SeedExpander seedExpander,
                         SplitPlanSelfReview selfReview,
                         CircuitSplitProperties properties,
                         @Value("${spring.ai.openai.chat.options.model:unknown}") String modelName) {
        this.producer = producer;
        this.digestBuilder = digestBuilder;
        this.seedExpander = seedExpander;
        this.selfReview = selfReview;
        this.properties = properties;
        this.modelName = modelName;
        this.executor = Executors.newCachedThreadPool(daemonFactory());
    }

    /**
     * 编排一次 AI 计划。
     *
     * @param graph                中立图（L0）
     * @param request              {@code /ai} 请求（可空）
     * @param diagramJsonMetadata  预留：未来 L3 可在此注入历史图规模摘要（当前零 DB，恒走回退）
     * @return AI 计划结果（含 provenance / unmatchedSeeds / explanation / lastGateReport / 降级标记）
     */
    public AiPlanResult plan(SplitGraph graph, AiSplitPlanRequest request, String diagramJsonMetadata) {
        CircuitSplitProperties.Ai ai = properties.getAi();

        // 1) 摘要（禁整图）+ digestHash
        SplitDigestLimitsResolver.Resolved resolved = SplitDigestLimitsResolver.resolve(
                null, ai.getDigestMaxNodes(), ai.getDigestMaxNodesDefault());
        SplitDigestLimits limits = SplitDigestLimits.from(ai, resolved);
        SplitDigest digest = digestBuilder.build(graph, limits);
        String digestJson = digest.toJson(MAPPER);
        String digestHash = sha256(digestJson);

        // 2) provenance（除 lastGateReport 外先填全）
        ProvenanceVO provenance = new ProvenanceVO();
        provenance.setPlanner(CircuitSplitProperties.PLANNER_AI);
        provenance.setModel(modelName);
        provenance.setDigestHash(digestHash);
        provenance.setParams(buildParams(limits, ai));

        // 3) 闸门上下文（G1：**不在主线程 set**，而是在真正执行 propose/repair 的线程内 set，
        //    否则 @Tool validateSplitPlan 跨线程读不到，双入口模型自修会静默失效）
        SplitPlanGateContext ctx = SplitPlanGateContext.of(graph);
        Call call = callPropose(digestJson, request == null ? null : request.getIntent(), ctx);
        if (call.reason() != null) {
            log.warn("AI 计划降级：{}", call.reason());
            return AiPlanResult.degraded(call.reason(), GateReport.fail(List.of()), provenance, call.text());
        }
        String raw = call.text();
        if (raw == null || raw.isBlank()) {
            return AiPlanResult.degraded("模型不可用", GateReport.fail(List.of()), provenance, raw);
        }

        AiPlanDraft initial;
        try {
            initial = SplitPlanJsonParser.parseLenient(raw);
        } catch (IllegalArgumentException e) {
            log.warn("AI 计划降级：模型输出无法解析");
            return AiPlanResult.degraded("模型输出无法解析", GateReport.fail(List.of()), provenance, raw);
        }

        // 4) 自审（严格递减 + 熔断；超轮次 → 未过）。回修同样在 worker 线程内 set(ctx)
        SplitPlanSelfReview.Config config = new SplitPlanSelfReview.Config(ai.getMaxRounds(), ai.getMaxNoImprove());
        SplitPlanSelfReview.Result reviewed = selfReview.run(raw, initial, ctx,
                (current, report) -> safeRepair(current, report, ctx), config);
        GateReport finalReport = new GateReport(reviewed.valid(), reviewed.violations());
        provenance.setLastGateReport(toGateReportVo(finalReport));

        if (!reviewed.valid()) {
            log.warn("AI 计划降级：闸门 {} 轮未通过，violations={}", reviewed.rounds(),
                    reviewed.violations().size());
            return AiPlanResult.degraded("闸门 " + reviewed.rounds() + " 轮未通过", finalReport, provenance, raw);
        }

        // 5) 种子展开（空分区丢弃 + unmatchedSeeds）
        AiPlanDraft finalDraft = SplitPlanJsonParser.parseLenient(reviewed.planJson());
        SeedExpander.ExpandResult expand = seedExpander.expand(finalDraft, graph);
        SplitPlan plan = toPlan(expand, graph);
        String resolvedJson = toJson(expand.parts());
        List<String> explanation = explanationOf(finalDraft);
        log.info("AI 计划完成：分组数={}，unmatchedSeeds={}，digestHash={}",
                expand.parts().size(), expand.unmatchedSeeds().size(), digestHash);
        return new AiPlanResult(plan, provenance, expand.unmatchedSeeds(), explanation,
                finalReport, false, null, raw, resolvedJson);
    }

    // ------------------------------------------------------------------ 模型调用（带超时）

    /**
     * 同步调用模型产出初版计划，<b>强制可配超时</b>（超时 → 确定性降级，不挂死请求）。
     *
     * <p><b>G1</b>：{@code ctx} 在提交的任务体内 set/clear（即 {@code producer.propose} 真正运行的
     * worker 线程），使 {@code @Tool validateSplitPlan} 能读到上下文；主线程不再 set（避免误导）。
     */
    private Call callPropose(String digestJson, String intent, SplitPlanGateContext ctx) {
        long timeout = Math.max(1L, properties.getAi().getTimeoutMs());
        Future<String> future;
        try {
            future = executor.submit(() -> {
                SplitPlanGateContextHolder.set(ctx);
                try {
                    return producer.propose(digestJson, intent);
                } finally {
                    SplitPlanGateContextHolder.clear();
                }
            });
        } catch (RuntimeException e) {
            log.warn("模型提交失败：{}", e.getMessage());
            return new Call(null, "模型不可用");
        }
        try {
            return new Call(future.get(timeout, TimeUnit.MILLISECONDS), null);
        } catch (TimeoutException e) {
            future.cancel(true);
            return new Call(null, "模型调用超时（>" + humanTimeout(timeout) + "）");
        } catch (ExecutionException e) {
            String reason = normalizeFailure(e.getCause());
            log.warn("模型调用失败：{}", reason);
            return new Call(null, reason);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            return new Call(null, "模型不可用");
        }
    }

    /**
     * 回修调用（在 worker 线程内 set/clear ctx；异常/超时 → 返回 null，由自审按「候选无法解析」跳过本轮）。
     */
    private String safeRepair(String currentPlanJson, GateReport report, SplitPlanGateContext ctx) {
        long timeout = Math.max(1L, properties.getAi().getTimeoutMs());
        try {
            Future<String> future = executor.submit(() -> {
                SplitPlanGateContextHolder.set(ctx);
                try {
                    return producer.repair(currentPlanJson, report);
                } finally {
                    SplitPlanGateContextHolder.clear();
                }
            });
            return future.get(timeout, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            log.warn("模型回修超时（>{}），跳过本轮", humanTimeout(timeout));
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("模型回修失败，跳过本轮：{}", e.getMessage());
            return null;
        }
    }

    /**
     * 超时文案（避免 {@code >0s} 无信息量）：整秒用 {@code Ns}，否则用 {@code Nms}。
     */
    static String humanTimeout(long timeoutMs) {
        if (timeoutMs > 0 && timeoutMs % 1000 == 0) {
            return (timeoutMs / 1000) + "s";
        }
        return timeoutMs + "ms";
    }

    private static String normalizeFailure(Throwable cause) {
        String message = cause == null ? null : cause.getMessage();
        if (message != null && message.contains("超时")) {
            return message;
        }
        return "模型不可用";
    }

    // ------------------------------------------------------------------ 组装

    /**
     * 展开结果 → {@code SplitPlan}（AI 计划无关键词冲突 / 未匹配关键词）。
     */
    private SplitPlan toPlan(SeedExpander.ExpandResult expand, SplitGraph graph) {
        List<SplitGroupDraft> groups = expand.parts();
        LinkedHashMap<String, String> names = new LinkedHashMap<>();
        LinkedHashMap<String, List<String>> members = new LinkedHashMap<>();
        for (SplitGroupDraft group : groups) {
            names.put(group.key(), group.name());
            members.put(group.key(), group.nodeIds());
        }
        List<SplitContainerConflict> containerConflicts = graph.containerIndex().conflictsFor(names, members);
        return new SplitPlan(groups, List.of(), List.of(), CircuitTracePlanner.totalNodes(graph), containerConflicts);
    }

    /**
     * 组级理由 + 全局说明（只读展示）。
     */
    private static List<String> explanationOf(AiPlanDraft draft) {
        List<String> explanation = new ArrayList<>();
        for (AiPlanDraft.Part part : draft.parts()) {
            if (explanation.size() >= MAX_EXPLANATION) {
                break;
            }
            if (part != null && part.reason() != null && !part.reason().isBlank()) {
                String name = part.name() == null ? "" : part.name();
                explanation.add(name + "：" + part.reason());
            }
        }
        explanation.addAll(draft.notes());
        return explanation;
    }

    private LinkedHashMap<String, Object> buildParams(SplitDigestLimits limits, CircuitSplitProperties.Ai ai) {
        LinkedHashMap<String, Object> params = new LinkedHashMap<>(limits.toParams());
        params.put("maxRounds", ai.getMaxRounds());
        params.put("timeoutMs", ai.getTimeoutMs());
        params.put("unitIdScheme", UNIT_ID_SCHEME);
        return params;
    }

    private static GateReportVO toGateReportVo(GateReport report) {
        if (report == null) {
            return null;
        }
        GateReportVO vo = new GateReportVO();
        vo.setValid(report.valid());
        vo.setViolationCount(report.violationCount());
        List<GateReportVO.ViolationVO> violations = new ArrayList<>();
        for (ValidationError error : report.violations()) {
            GateReportVO.ViolationVO item = new GateReportVO.ViolationVO();
            item.setRule(error.rule());
            item.setPath(error.path());
            item.setMsg(error.msg());
            item.setExpected(error.expected());
            violations.add(item);
        }
        vo.setViolations(violations);
        return vo;
    }

    private static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * SHA-256（语义摘要复现用）。
     */
    static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static ThreadFactory daemonFactory() {
        AtomicInteger seq = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, "circuit-split-ai-" + seq.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    /**
     * 释放线程池（优雅停机）。
     */
    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    /**
     * 模型调用结果（{@code reason != null} 表示失败/超时，应降级）。
     */
    private record Call(String text, String reason) {
    }
}
