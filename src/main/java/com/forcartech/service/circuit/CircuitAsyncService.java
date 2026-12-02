package com.forcartech.service.circuit;

import com.forcartech.model.dto.circuit.CircuitGenerateRequest;

import java.util.List;

/**
 * @author zyj
 * @date 2026/7/31 15:00
 * @description
 */
public interface CircuitAsyncService {

    /**
     * 生成电路图
     * @param taskId
     * @param diagramId
     */
    void generateCircuitDiagram(String taskId, Long diagramId);
}
