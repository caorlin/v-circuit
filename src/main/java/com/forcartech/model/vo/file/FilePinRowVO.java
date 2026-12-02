package com.forcartech.model.vo.file;

import com.alibaba.excel.annotation.ExcelProperty;
import com.forcartech.common.util.CircuitPdfPinExtractor.PinRow;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
@Schema(description = "原理图针脚明细")
public class FilePinRowVO {

    @ExcelProperty(value = "图纸编号", index = 0)
    private final String nodeCode;

    @ExcelProperty(value = "器件名称", index = 1)
    private final String componentName;

    @ExcelProperty(value = "针脚号", index = 2)
    private final String pinNumber;

    @ExcelProperty(value = "定义", index = 3)
    private final String definition;

    @ExcelProperty(value = "PDF 页码", index = 4)
    @Schema(description = "PDF 页码，从 1 开始")
    private final Integer pageNumber;

    @ExcelProperty(value = "状态", index = 5)
    private final String status;

    public static FilePinRowVO from(PinRow row) {
        return new FilePinRowVO(row.nodeCode(), row.componentName(), row.pinNumber(),
                row.definition(), row.pageNumber(), row.status());
    }
}
