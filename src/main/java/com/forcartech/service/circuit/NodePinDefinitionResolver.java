package com.forcartech.service.circuit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forcartech.mapper.file.CircuitNodePinFunctionMapper;
import com.forcartech.model.dto.circuit.NodePinKey;
import com.forcartech.model.entity.CircuitNodePinFunction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 在生成前按车型一次性解析本次涉及的针脚功能。 */
@Service
@RequiredArgsConstructor
public class NodePinDefinitionResolver {
    private final CircuitNodePinFunctionMapper mapper;

    public Map<NodePinKey, String> resolve(Long projectId, Long vehicleModelId, Collection<NodePinKey> pins) {
        Set<NodePinKey> requested = pins.stream().filter(pin -> !pin.nodeCode().startsWith("SP_"))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (requested.isEmpty()) {
            return Map.of();
        }
        Set<String> nodeCodes = requested.stream().map(NodePinKey::nodeCode).collect(Collectors.toSet());
        var saved = mapper.selectList(new LambdaQueryWrapper<CircuitNodePinFunction>()
                .eq(CircuitNodePinFunction::getProjectId, projectId)
                .eq(CircuitNodePinFunction::getVehicleModelId, vehicleModelId)
                .in(CircuitNodePinFunction::getNodeCode, nodeCodes));
        Map<NodePinKey, Set<String>> meanings = new LinkedHashMap<>();
        Set<NodePinKey> conflicts = new LinkedHashSet<>();
        for (CircuitNodePinFunction row : saved) {
            if (row.getPinNumber() == null || row.getDefinition() == null || row.getDefinition().isBlank()) {
                continue;
            }
            NodePinKey key = new NodePinKey(row.getNodeCode(), row.getPinNumber());
            if (!requested.contains(key)) {
                continue;
            }
            if ("定义冲突，待复核".equals(row.getStatus())) {
                conflicts.add(key);
            }
            if ("已找到".equals(row.getStatus())) {
                meanings.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(row.getDefinition().strip());
            }
        }
        Map<NodePinKey, String> resolved = new LinkedHashMap<>();
        for (NodePinKey key : requested) {
            Set<String> definitions = meanings.getOrDefault(key, Set.of());
            // 功能只是可选标注，缺失或冲突时留空，电路仍按接线关系生成。
            if (definitions.size() == 1 && !conflicts.contains(key)) {
                resolved.put(key, definitions.iterator().next());
            }
        }
        return resolved;
    }
}
