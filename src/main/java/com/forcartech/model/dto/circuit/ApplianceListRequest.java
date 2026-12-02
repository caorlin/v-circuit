package com.forcartech.model.dto.circuit;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/27 11:10
 * @description
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "电器清单查询参数")
public class ApplianceListRequest extends PageRequest implements Serializable {
    @Schema(description = "电器清单id")
    private Long applianceListId;

    @Serial
    private static final long serialVersionUID = 1L;
}
