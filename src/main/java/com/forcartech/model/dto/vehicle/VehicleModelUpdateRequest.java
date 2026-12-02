package com.forcartech.model.dto.vehicle;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/8/24
 * @description 车型更新请求
 */
@Data
@Schema(description = "车型更新请求")
public class VehicleModelUpdateRequest implements Serializable {

    @Schema(description = "车型ID", example = "1")
    private Long id;

    @Schema(description = "品牌名称", example = "大众")
    private String brandName;

    @Schema(description = "车系名称", example = "速腾")
    private String seriesName;

    @Schema(description = "车型名称", example = "速腾 1.4T")
    private String modelName;

    @Schema(description = "车型代码", example = "ST-14T")
    private String modelCode;

    @Schema(description = "年款", example = "2024")
    private Integer year;

    @Serial
    private static final long serialVersionUID = 1L;
}
