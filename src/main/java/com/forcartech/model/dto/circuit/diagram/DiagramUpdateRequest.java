package com.forcartech.model.dto.circuit.diagram;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/8/25 11:54
 * @description
 */
@Data
@Schema(description = "电路图更新请求")
public class DiagramUpdateRequest implements Serializable {
    @Schema(description = "电路图名称")
    private String name;

    @Schema(description = "车辆模型ID")
    private Long vehicleModelId;

    @Schema(description = "电路图JSON数据")
    private String circuitDiagramJson;

    @Serial
    private static final long serialVersionUID = 1L;
}
