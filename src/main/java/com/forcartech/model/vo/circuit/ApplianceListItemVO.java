package com.forcartech.model.vo.circuit;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * @author zyj
 * @date 2026/7/27 10:58
 * @description
 */
@Data
@Schema(description = "电器清单详情模型")
public class ApplianceListItemVO implements Serializable {
    /**
     * 清单id
     */
    @Schema(description = "电器清单清单id")
    private Long id;

    /**
     * 所属项目
     */
    @Schema(description = "所属项目")
    private String projectName;

    /**
     * 所属车型
     */
    @Schema(description = "所属车型",example = "品牌名称/车系名称/车型名称")
    private Long vehicleModelName;

    /**
     * 模块名称（如电源模块、控制模块）
     */
    @Schema(description = "清单名称（如电源模块、控制模块")
    private String applianceListName;

    /**
     * 图纸编号
     */
    @Schema(description = "图纸编号")
    private String drawingNo;

    /**
     * 编号
     */
    @Schema(description = "编号")
    private String number;

    /**
     * 元件/部件名称
     */
    @Schema(description = "元件/部件名称")
    private String partName;

    /**
     * 针脚数量
     */
    @Schema(description = "针脚数量")
    private String pinCount;

    @Schema(description = "元件类型")
    private String type;

    /**
     * 说明
     */
    @Schema(description = "说明")
    private String explanation;

    /**
     * 备注
     */
    @Schema(description = "备注")
    private String remarks;

    /**
     * 描述
     */
    @Schema(description = "描述")
    private String description;

    /**
     * 创建者
     */
    @Schema(description = "创建者")
    private String creator;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 更新日期
     */
    @Schema(description = "更新日期")
    private LocalDateTime updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
