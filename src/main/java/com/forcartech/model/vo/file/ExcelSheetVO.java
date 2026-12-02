package com.forcartech.model.vo.file;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/10 13:40
 * @description
 */
@Data
@Schema(description = "Excel Sheet 视图")
public class ExcelSheetVO implements Serializable {
    @Schema(description = "sheetName")
    private String sheetName;
    @Schema(description = "总行数")
    private Integer rowCount;
    @Schema(description = "总列数")
    private Integer colCount;

    @Serial
    private static final long serialVersionUID = 1L;
}
