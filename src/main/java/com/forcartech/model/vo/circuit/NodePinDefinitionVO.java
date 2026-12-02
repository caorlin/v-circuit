package com.forcartech.model.vo.circuit;

import com.forcartech.model.entity.CircuitNodePinFunction;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "车型针脚定义及来源文件")
public class NodePinDefinitionVO extends CircuitNodePinFunction {
    @Schema(description = "来源 PDF 的原始文件名，手动录入或来源不可用时为空")
    private String sourceFileName;
}
