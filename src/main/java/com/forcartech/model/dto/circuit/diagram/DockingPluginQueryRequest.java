package com.forcartech.model.dto.circuit.diagram;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * 对插关系表
 *
 * @author zyj
 * @TableName circuit_docking_plugin
 */
@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "对插关系请求")
public class DockingPluginQueryRequest extends PageRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}