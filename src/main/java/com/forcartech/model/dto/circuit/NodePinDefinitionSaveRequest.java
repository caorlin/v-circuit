package com.forcartech.model.dto.circuit;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "新增或修改车型针脚定义")
public record NodePinDefinitionSaveRequest(
        Long projectId,
        Long vehicleModelId,
        String nodeCode,
        String pinNumber,
        String componentName,
        String definition
) {
}
