package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 电路图血缘元信息（编辑 / 查看页用，不含 {@code diagram_json}）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 画布接口 {@code getCircuitDiagram} 只回一段 JSON 字符串，页面拿不到来源信息，
 * 所以血缘单独走这个 VO：编辑页据此显示「这是〈源图名〉拆出来的第 N 张」，并把
 * 「撤销这批拆分」入口从拆分弹窗里救出来（离开弹窗原本就没机会回滚了）。
 * <p>{@code Long} 字段与 {@code id} 同口径直接输出，由前端 {@code parseJsonPreservingIds}
 * 保留为字符串防精度，后端不加 {@code ToStringSerializer}。
 */
@Data
@Schema(description = "电路图血缘元信息VO")
public class CircuitDiagramMetaVO implements Serializable {

    @Schema(description = "电路图ID")
    private Long id;

    @Schema(description = "电路图名称")
    private String name;

    @Schema(description = "电路图状态：NOT_STARTED/IN_PROGRESS/COMPLETED/FAILED")
    private String status;

    @Schema(description = "电路图状态描述")
    private String statusDesc;

    @Schema(description = "所属项目ID")
    private Long projectId;

    @Schema(description = "关联车型ID")
    private Long vehicleModelId;

    @Schema(description = "源电路图ID：非空即代表这张图是拆分产物；普通图为 null")
    private Long sourceDiagramId;

    @Schema(description = "源电路图名称：源图已删除时为空串")
    private String sourceDiagramName;

    @Schema(description = "拆分批次标识：同一次拆出来的多张图共享；普通图为 null")
    private String splitGroup;

    /**
     * 族内序号，仅拆分产物有值：同族按 id 升序后自己是第几张（源图自己是第 1 张，
     * 所以第一张子图是 2）。源图已删除时只剩子图，从 1 起算。
     */
    @Schema(description = "该图在同族里的序号（1 起）：仅拆分产物有值，根图为 null")
    private Integer splitIndex;

    @Schema(description = "同族图数量：根行=已拆出的子图张数；子图行=整族张数（含源图）")
    private Integer splitCount;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
