package com.forcartech.model.dto.circuit.diagram;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/9/3 15:48
 * @description
 */
@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "电路图查询请求")
public class DiagramQueryRequest extends PageRequest implements Serializable {
    @Schema(description = "电路名称")
    private String name;
    @Schema(description = "车辆模型ID")
    private Long vehicleModelId;

    /**
     * 折叠模式：{@code true} 时只返回根图（{@code source_diagram_id IS NULL}），
     * 根行上带 {@code splitCount}；子图由前端展开时用 {@link #sourceDiagramId} 现拉。
     * 这样分页天然按根图计数，一族不会被页边界切开。
     */
    @Schema(description = "折叠模式：只返回根图，默认 false（全部平铺，同族连续）")
    private Boolean treeMode;

    /**
     * 只取这张源图拆出来的子图（展开某个族时用）。必须与路径上的 projectId 同时约束，不能越项目。
     */
    @Schema(description = "按源图ID拉它的拆分产物（展开子树时用）")
    private Long sourceDiagramId;

    @Serial
    private static final long serialVersionUID = 1L;
}
