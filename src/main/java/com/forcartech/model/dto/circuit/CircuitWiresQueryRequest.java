package com.forcartech.model.dto.circuit;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/8/3 15:50
 * @description
 */
@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "获取连接关系查询数据")
public class CircuitWiresQueryRequest extends PageRequest implements Serializable {
    @Schema(description = "电路图id")
    private Long diagramId;

    @Serial
    private static final long serialVersionUID = 1L;
}
