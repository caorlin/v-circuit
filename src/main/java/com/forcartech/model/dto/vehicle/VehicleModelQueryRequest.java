package com.forcartech.model.dto.vehicle;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/8/24 17:30
 * @description
 */
@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "车辆型号查询请求")
public class VehicleModelQueryRequest extends PageRequest implements Serializable {
    @Schema(description = "品牌名称")
    private String brandName;
    @Schema(description = "车系名称")
    private String seriesName;
    @Schema(description = "车型名称")
    private String modelName;
    @Schema(description = "vin")
    private String vin;

    @Serial
    private static final long serialVersionUID = 1L;
}
