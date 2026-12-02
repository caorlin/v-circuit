package com.forcartech.model.dto.circuit.diagram;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/9/3 15:36
 * @description
 */
@Data
@Schema(description = "创建电路图请求")
public class DiagramCreateRequest implements Serializable {
    @Schema(description = "车辆模型ID")
    private Long vehicleModelId;
    @Schema(description = "电路图名称")
    private String name;

    @Serial
    private static final long serialVersionUID = 1L;
}