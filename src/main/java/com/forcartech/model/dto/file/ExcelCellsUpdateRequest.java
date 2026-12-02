package com.forcartech.model.dto.file;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/10 17:28
 * @description
 */
@Data
@Schema(description = "Excel 修改请求模型")
public class ExcelCellsUpdateRequest implements Serializable {
    @Schema(description = "第几列")
    private int row;
    @Schema(description = "第几行")
    private int col;
    @Schema(description = "修改的内容")
    private Object value;
}
