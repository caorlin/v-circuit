package com.forcartech.model.dto.circuit.diagram;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 拆分回滚请求。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 按批次整批撤销 apply 新建的电路图（源图不动）。
 */
@Data
@Schema(description = "拆分回滚请求")
public class SplitRollbackRequest implements Serializable {

    /**
     * 拆分批次标识（必填；首尾空白 trim 后匹配）
     */
    @Schema(description = "拆分批次标识")
    private String splitGroup;

    @Serial
    private static final long serialVersionUID = 1L;
}
