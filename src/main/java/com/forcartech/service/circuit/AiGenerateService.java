package com.forcartech.service.circuit;

import org.springframework.web.multipart.MultipartFile;

/**
 * @author zyj
 * @date 2026/9/14 14:49
 * @description
 */
public interface AiGenerateService {
    /**
     * 根据图结构json生成电路json
     *
     * @param graphJson 图结构json
     * @return 电路json
     */
    String renderingCircuitJson(String graphJson);

    /**
     * 根据图片绘制电路节点
     *
     * @param file            图片文件
     * @param symbolicMessage 符号信息
     * @return 电路节点json
     */
    String drawSymbolGeometry(MultipartFile file, String symbolicMessage);
}
