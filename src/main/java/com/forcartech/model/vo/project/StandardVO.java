package com.forcartech.model.vo.project;

import com.forcartech.model.entity.FuseColor;
import com.forcartech.model.entity.ShapeStyle;
import com.forcartech.model.entity.SymbolGeometry;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @author zyj
 * @date 2026/9/21 09:27
 * @description
 */
@Data
@Schema(description = "标准配置详情")
public class StandardVO implements Serializable {
    @Schema(description = "项目ID")
    private Long projectId;
    @Schema(description = "保险丝颜色配置列表")
    private List<FuseColor> fuseColors;
    @Schema(description = "形状样式配置列表")
    private List<ShapeStyle> shapeStyles;
    @Schema(description = "符号几何配置列表")
    private List<SymbolGeometry> symbols;

    @Serial
    private static final long serialVersionUID = 1L;
}
