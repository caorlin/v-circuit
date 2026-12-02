package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/21 14:34
 * @description
 */
@Data
public class CircuitVertexVO implements Serializable {
    /**
     * 图纸编号
     */
    @Schema(description = "图纸编号")
    private String nodeNo;

    /**
     * 名称
     */
    @Schema(description = "名称")
    private String nodeName;

    /**
     * 孔位
     */
    @Schema(description = "孔位")
    private String pin;

    /**
     * 针脚号
     */
    @Schema(description = "针脚号")
    private String pinNo;

    /**
     * 节点类型
     */
    @Schema(description = "节点类型")
    private String nodeType;

    @Serial
    private static final long serialVersionUID = 1L;
}
