package com.forcartech.service.circuit.impl;

import cn.hutool.core.util.ObjectUtil;
import com.forcartech.model.entity.CircuitDiagram;
import com.forcartech.service.circuit.CircuitAsyncService;
import com.forcartech.service.circuit.CircuitDiagramService;
import com.forcartech.service.circuit.CircuitWiresService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * @author zyj
 * @date 2026/7/31 15:01
 * @description
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CircuitAsyncServiceImpl implements CircuitAsyncService {
    private final CircuitDiagramService circuitDiagramService;
    private final CircuitWiresService circuitWiresService;

    @Override
    @Async("taskExecutor")
    public void generateCircuitDiagram(String taskId, Long diagramId) {
        log.info("开始创建电路图，taskId={},diagramId={}", taskId, diagramId);
        //获取电路图信息
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("获取电路图信息失败,电路图数据不存在,diagramId={}", diagramId);
            return;
        }
        circuitWiresService.generateGraph(taskId, circuitDiagram);
    }
}
