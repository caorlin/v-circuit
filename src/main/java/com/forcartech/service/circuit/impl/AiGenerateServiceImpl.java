package com.forcartech.service.circuit.impl;

import cn.hutool.core.text.CharSequenceUtil;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.forcartech.ai.constant.PromptConstant;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.service.circuit.AiGenerateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.Set;

/**
 * @author zyj
 * @date 2026/9/14 14:50
 * @description
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiGenerateServiceImpl implements AiGenerateService {
    private final ReactAgent circuitLayoutReactAgent;
    private final ChatModel chatModel;

    @Override
    public String renderingCircuitJson(String graphJson) {
        log.info("开始执行渲染电路json,graphJsonSize={}", graphJson.length());
        if (CharSequenceUtil.isBlank(graphJson)) {
            log.error("执行渲染电路json失败,输入的图结构json为空");
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "输入的图结构json为空");
        }
        try {
            //加载参考图片
            ClassPathResource resource = new ClassPathResource("skills/circuit-layout-skill/references/reference_circuit_diagram.png");
            Media media = new Media(MimeTypeUtils.IMAGE_PNG, resource);

            //创建用户提示词
            UserMessage userMessage = UserMessage.builder()
                    .text(PromptConstant.CIRCUIT_RENDERING_PROMPT.replace("{Json}", graphJson))
                    .media(media)
                    .build();

            //调用生成渲染图
            AssistantMessage message = circuitLayoutReactAgent.call(userMessage);
            String result = message.getText();
            if (CharSequenceUtil.isBlank(result)) {
                log.warn("执行渲染电路json结果为空");
                return "";
            }
            log.info("执行渲染电路json成功,size={}", result.length());
            return result;
        } catch (Exception e) {
            log.error("执行渲染电路json失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, e.getMessage());
        }
    }

    @Override
    public String drawSymbolGeometry(MultipartFile file, String symbolicMessage) {
        log.info("开始使用AI绘制电路节点,fileName={}", file.getOriginalFilename());
        if (file.isEmpty()) {
            log.error("执行绘制电路节点失败,输入的文件为空");
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "输入的文件为空");
        }
        try {
            //构建系统提示词
            SystemMessage systemMessage = SystemMessage.builder()
                    .text(PromptConstant.CIRCUIT_NODE_DRAW_PROMPT)
                    .build();
            //构建用户提示词
            UserMessage userMessage = UserMessage.builder()
                    .text(symbolicMessage)
                    .media(new Media(MimeTypeUtils.IMAGE_PNG, new ByteArrayResource(file.getBytes())))
                    .build();
            //调用生成电路节点图片
            String result = chatModel.call(systemMessage, userMessage);
            log.info("执行绘制电路节点成功,resultSize={}", result.length());
            return result;
        } catch (Exception e) {
            log.error("执行绘制电路节点失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "执行绘制电路节点失败");
        }
    }
}
