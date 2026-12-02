package com.forcartech.model.vo.vechicle;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * @author zyj
 * @date 2026/8/14 16:08
 * @description
 */
@Data
@Schema(description = "车型列表")
public class VehicleModelVO implements Serializable {
    @Schema(description = "车型ID")
    private Long id;

    @Schema(description = "vin")
    private String vin;

    @Schema(description = "品牌名称")
    private String brandName;

    @Schema(description = "系列名称")
    private String seriesName;

    @Schema(description = "车型名称")
    private String modelName;

    @Schema(description = "年款")
    private Integer year;

    @Schema(description = "创建人")
    private String creator;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
