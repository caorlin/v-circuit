package com.forcartech.common.core.layout;

import com.forcartech.model.dto.graph.x6.ValidationError;
import com.forcartech.common.core.render.ScreenshotRenderer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 视觉排版顾问：截图当前图 → 与参考图对比 → 转成 rule=8 的排版建议（设计文档 §3.8）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description 把 {@link ScreenshotRenderer}（后端截图）与 {@link VisualReviewer}（视觉判定）串起来，
 * 作为 {@link SelfReviewLoop.LayoutAdvisor} 的唯一 Spring 实现。
 * <p><b>降级原则</b>：任一环节不可用（无 Chrome、CDN 拉不到 X6、视觉模型报错）一律返回空列表，
 * 循环据此提前收敛，不阻断主链路，也不空烧 token。
 * <p><b>铁律</b>：这里只产出"建议"，是否采纳由 {@link LayoutScorer} 的分数严格递增裁定，
 * 视觉模型的判断本身不构成通过依据。
 */
@Slf4j
@Component
public class VisualLayoutAdvisor implements SelfReviewLoop.LayoutAdvisor {

    /** 单轮最多回喂多少条建议，避免视觉模型刷屏把提示词撑爆 */
    private static final int MAX_ADVICE = 10;

    private final VisualReviewer visualReviewer;
    private final ScreenshotRenderer screenshotRenderer;

    /**
     * Spring 注入入口。
     *
     * <p>本类有两个构造器，必须显式标注 {@code @Autowired} 指明用哪一个，
     * 否则 Spring 会因为"存在多个候选且没有无参构造器"直接报 No default constructor found。
     */
    @Autowired
    public VisualLayoutAdvisor(ChatModel openAiChatModel) {
        this(openAiChatModel, new ScreenshotRenderer(ScreenshotRenderer.Config.defaults()));
    }

    public VisualLayoutAdvisor(ChatModel openAiChatModel, ScreenshotRenderer screenshotRenderer) {
        this.visualReviewer = new VisualReviewer(openAiChatModel);
        this.screenshotRenderer = screenshotRenderer == null
                ? new ScreenshotRenderer(ScreenshotRenderer.Config.defaults())
                : screenshotRenderer;
    }

    @Override
    public List<ValidationError> advise(String currentJson) {
        if (currentJson == null || currentJson.isBlank()) {
            return List.of();
        }
        Optional<ScreenshotRenderer.Shot> shot = screenshotRenderer.capture(currentJson);
        if (shot.isEmpty()) {
            log.warn("截图不可用（无 Chrome / 渲染失败），改用确定性排版目标");
            return deterministicAdvice();
        }
        ScreenshotRenderer.Shot image = shot.get();
        VisualReview review = visualReviewer.review(image.bytes(), toMimeType(image.mimeType()));
        if (!review.hasIssues()) {
            if (review.score() == null) {
                // 拿不到结构化结论（调用失败 / 解析失败）：不能据此认定"已经够好"，
                // 否则阶段二会被整段跳过，确定性规则也就没机会生效
                log.warn("视觉判定未返回可用结论（score 缺失），改用确定性排版目标");
                return deterministicAdvice();
            }
            log.info("视觉判定未发现排版问题,visualScore={},size={}x{}",
                    review.score(), image.width(), image.height());
            return List.of();
        }
        List<ValidationError> advice = new ArrayList<>();
        for (VisualReview.VisualIssue issue : review.issues()) {
            if (advice.size() >= MAX_ADVICE) {
                break;
            }
            advice.add(toError(issue));
        }
        log.info("视觉判定发现 {} 条排版问题,已转成 {} 条建议,visualScore={}",
                review.issues().size(), advice.size(), review.score());
        return advice;
    }

    /**
     * 视觉能力不可用时的兜底：把确定性排版目标作为一条建议交给修复模型。
     *
     * <p>否则「没装 Chrome」会静默等价于「排版已经没问题」，阶段二被整段跳过，
     * 电源置顶 / 接地置底 / 导线不重合这几条规则就永远没有机会生效。
     */
    private static List<ValidationError> deterministicAdvice() {
        return List.of(ValidationError.of(RULE_VISUAL, "$.nodes",
                "【排版目标】无法与参考图做视觉对比，请按确定性目标自查："
                        + "① 电源区 fuse-box 置于最上方、接地区 circuit-ground 置于最下方；"
                        + "② 避免上下相邻节点之间出现走线完全重合的连线；"
                        + "③ 端点对齐到同一列或同一行，节点之间不重叠。",
                "整图"));
    }

    /**
     * 视觉问题 → {@link ValidationError}（rule=8）。
     *
     * <p>{@code path} 只能给到 {@code $.nodes} / {@code $.edges} 这一级：视觉模型回的是节点 id 而不是数组下标，
     * 所以具体 id 放在 {@code expected} 里，让修复模型自己去定位。
     */
    private static ValidationError toError(VisualReview.VisualIssue issue) {
        String type = issue.type() == null || issue.type().isBlank() ? "other" : issue.type().trim();
        String target;
        if (!issue.cells().isEmpty()) {
            target = "涉及节点=" + String.join(",", issue.cells());
        } else if (!issue.edges().isEmpty()) {
            target = "涉及边=" + String.join(",", issue.edges());
        } else {
            target = "整图";
        }
        String hint = issue.hint() == null || issue.hint().isBlank() ? "与参考图排版不一致" : issue.hint().trim();
        String path = "edge_cross".equals(type) || "edge_overlap".equals(type) ? "$.edges" : "$.nodes";
        return ValidationError.of(RULE_VISUAL, path, "【视觉·" + type + "】" + hint, target);
    }

    private static MimeType toMimeType(String raw) {
        try {
            return raw == null || raw.isBlank() ? MimeTypeUtils.IMAGE_PNG : MimeTypeUtils.parseMimeType(raw);
        } catch (Exception e) {
            return MimeTypeUtils.IMAGE_PNG;
        }
    }
}
