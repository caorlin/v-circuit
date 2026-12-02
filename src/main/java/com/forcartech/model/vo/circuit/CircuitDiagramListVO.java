package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * @author zyj
 * @date 2026/8/14 10:34
 * @description
 */
@Data
@Schema(description = "电路图列表VO")
public class CircuitDiagramListVO implements Serializable {
    @Schema(description = "电路图ID")
    private Long id;

    @Schema(description = "电路图名称")
    private String name;

    @Schema(description = "关联的车型名称")
    private String vehicleModelName;

    /**
     * 电路图结果JSON数据
     */
    @Schema(description = "电路图结果JSON数据")
    private String diagramJson;

    @Schema(description = "电路图状态：NOT_STARTED/IN_PROGRESS/COMPLETED/FAILED")
    private String status;

    /**
     * 电路图状态中文描述
     */
    @Schema(description = "电路图状态描述：未开始/进行中/已完成/失败")
    private String statusDesc;

    /**
     * 创建人用户ID
     */
    @Schema(description = "创建人用户名称")
    private String creatorName;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    /**
     * 拆分血缘：列表页据此把「源图 → 拆分产物」拼成树。
     * Long 与 id 同一口径直接输出，由前端 parseJsonPreservingIds 保留为字符串防精度。
     */
    @Schema(description = "源电路图ID：非空即代表这张图是拆分产物；普通图为 null")
    private Long sourceDiagramId;

    @Schema(description = "拆分批次标识：同一次拆出来的多张图共享同一个值；普通图为 null")
    private String splitGroup;

    /**
     * 折叠模式（{@code treeMode=true}）下根行的「已拆出 N 张」计数；其余情况为 null。
     */
    @Schema(description = "该源图已拆出的子图数量：仅 treeMode 的根行有值，0/ null 表示没有产物")
    private Integer splitCount;

    @Serial
    private static final long serialVersionUID = 1L;
}
