package com.forcartech.model.dto.circuit;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "车型针脚定义分页查询")
public class NodePinDefinitionQueryRequest extends PageRequest {
    private Long projectId;
    private Long vehicleModelId;
    @Schema(description = "图纸编号，精确匹配")
    private String nodeCode;
    @Schema(description = "功能定义，包含匹配")
    private String definition;
}
