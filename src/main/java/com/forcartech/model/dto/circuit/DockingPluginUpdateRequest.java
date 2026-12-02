package com.forcartech.model.dto.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/10/12 16:13
 * @description
 */
@Data
@Schema(description = "插件更新请求")
public class DockingPluginUpdateRequest implements Serializable {
    @Schema(description = "主键")
    private Long id;

    /**
     * 线束名称A
     */
    @Schema(description = "线束名称A")
    private String harnessNameA;

    /**
     * 插件A
     */
    @Schema(description = "插件A")
    private String connectorA;

    /**
     * 连接符固定为《，保留字段兼容已有调用方。
     */
    @Schema(description = "连接符固定为《，由服务端统一设置")
    private String connectorSymbol;

    /**
     * 线束名称B
     */
    @Schema(description = "线束名称B")
    private String harnessNameB;

    /**
     * 插件B
     */
    @Schema(description = "插件B")
    private String connectorB;

    @Serial
    private static final long serialVersionUID = 1L;
}
