package com.forcartech.common.core.layout;

import com.fasterxml.jackson.databind.JsonNode;
import com.forcartech.model.dto.graph.x6.X6JsonCodec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;

import java.util.Optional;

/**
 * 视觉判定器（设计文档 §3.8）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description
 * <p><b>铁律：视觉模型的判定只是建议，最终采纳与否由 {@link LayoutScorer} 裁定。</b>
 * 视觉模型不懂电路，看走眼是常态。
 * <p>调用方式按设计走**裸 {@code ChatModel.call(Prompt)}**：
 * 自审是单轮"看图给结论"，不需要 think-act 循环，也规避 ReactAgent 透传 Media 的未知风险。
 * <p>本类不做 Spring 装配：由调用方传入具体 ChatModel（视觉端点）后使用。
 */
@Slf4j
public class VisualReviewer {

    /** 参考图在 classpath 下的位置（设计文档 §3.6.2 投喂点 ①） */
    public static final String REFERENCE_IMAGE_CLASSPATH =
            "skills/circuit-layout-skill/references/reference_circuit_diagram.png";

    private static final String REVIEW_PROMPT = """
            第一张图是参考样式，第二张图是本次生成的结果。
            请指出实际结果与参考图在**布局**上的差异：节点重叠、导线交叉、未对齐、元素缺失等。
            只输出 JSON，不要任何解释文字，格式：
            {"score":0-100,"issues":[{"type":"overlap|edge_cross|misalign|missing|other",
            "cells":["节点id"],"edges":["边id"],"hint":"一句话说明"}]}
            没有发现问题时输出 {"score":100,"issues":[]}。
            """;

    private final ChatModel visionChatModel;
    private final X6JsonCodec codec;
    private final Resource referenceImage;

    public VisualReviewer(ChatModel visionChatModel) {
        this(visionChatModel, X6JsonCodec.defaults(), classpathReferenceImage());
    }

    public VisualReviewer(ChatModel visionChatModel, X6JsonCodec codec, Resource referenceImage) {
        this.visionChatModel = visionChatModel;
        this.codec = codec == null ? X6JsonCodec.defaults() : codec;
        this.referenceImage = referenceImage;
    }

    /**
     * classpath 参考图；不存在时返回 null（降级为只看实际图）。
     */
    public static Resource classpathReferenceImage() {
        ClassPathResource resource = new ClassPathResource(REFERENCE_IMAGE_CLASSPATH);
        if (!resource.exists()) {
            log.warn("参考图不存在，视觉判定将只投喂实际渲染图：{}", REFERENCE_IMAGE_CLASSPATH);
            return null;
        }
        return resource;
    }

    /**
     * 对比式投喂：参考图 + 实际渲染图（§3.8.2）。
     *
     * @param actualImage 实际渲染截图字节
     * @param mimeType    实际图 MIME 类型
     * @return 判定结果；调用失败或无图可投喂时返回 {@link VisualReview#empty()}
     */
    public VisualReview review(byte[] actualImage, MimeType mimeType) {
        if (actualImage == null || actualImage.length == 0) {
            return VisualReview.empty();
        }
        try {
            Media actualMedia = new Media(mimeType == null ? MimeTypeUtils.IMAGE_PNG : mimeType,
                    new ByteArrayResource(actualImage));
            // 用 var 承接 builder：不同版本 UserMessageBuilder 的可见性/嵌套名不一致，避免编译期耦合
            var builder = UserMessage.builder().text(REVIEW_PROMPT);
            if (referenceImage != null) {
                builder.media(new Media(MimeTypeUtils.IMAGE_PNG, referenceImage));
            }
            builder.media(actualMedia);

            ChatResponse response = visionChatModel.call(new Prompt(builder.build()));
            String text = response == null || response.getResult() == null
                    ? null : response.getResult().getOutput().getText();
            return parse(text);
        } catch (Exception e) {
            // 视觉自审失败只降级，不阻断主链路（设计文档 §7）
            log.warn("视觉判定失败，已降级跳过：{}", e.getMessage());
            return VisualReview.empty();
        }
    }

    /**
     * 容错解析模型返回的结构化判定（复用 §3.2.3 的剥壳层）。
     */
    public VisualReview parse(String raw) {
        Optional<JsonNode> tree = codec.readTreeLenient(raw);
        if (tree.isEmpty()) {
            log.warn("视觉判定返回无法解析为 JSON，按无问题处理");
            return VisualReview.empty();
        }
        try {
            return codec.objectMapper().treeToValue(tree.get(), VisualReview.class);
        } catch (Exception e) {
            log.warn("视觉判定结构不符合约定，按无问题处理：{}", e.getMessage());
            return VisualReview.empty();
        }
    }
}
