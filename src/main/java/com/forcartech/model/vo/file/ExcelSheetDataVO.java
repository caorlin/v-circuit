package com.forcartech.model.vo.file;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @author zyj
 * @date 2026/7/10 11:35
 * @description
 */
@Data
@Schema(description = "EXCEL 结果视图")
public class ExcelSheetDataVO implements Serializable {
    @Schema(description = "总行数")
    private Long totalRows;
    @Schema(description = "当前页码（从1开始）")
    private Integer pageNumber;
    @Schema(description = "每页显示行数")
    private Integer pageSize;
    @Schema(description = "当前Sheet名称")
    private String sheetName;
    @Schema(description = "列头文本列表")
    private List<String> headers;
    @Schema(description = "当前页的行数据")
    private List<List<String>> rows;

    @Serial
    private static final long serialVersionUID = 1L;
}
