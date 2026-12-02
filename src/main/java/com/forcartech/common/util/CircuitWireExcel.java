package com.forcartech.common.util;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

import static com.forcartech.common.constant.ExcelConstant.CIRCUIT_WIRE_TABLE_SHEET_NAME;

/** 线束接线导入模板，与导入模型的前十一列顺序保持一致。 */
public final class CircuitWireExcel {
    private static final List<String> HEADERS = List.of(
            "序号", "线号", "线束名称", "From", "孔位1(From)", "To", "孔位2(To)",
            "线径", "线色", "导线标准", "模块代码");

    private CircuitWireExcel() {
    }

    public static void writeTemplate(OutputStream output) throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet(CIRCUIT_WIRE_TABLE_SHEET_NAME);
            var textStyle = workbook.createCellStyle();
            textStyle.setDataFormat(workbook.createDataFormat().getFormat("@"));
            var font = workbook.createFont();
            font.setBold(true);
            var headerStyle = workbook.createCellStyle();
            headerStyle.setFont(font);
            var header = sheet.createRow(0);
            for (int index = 0; index < HEADERS.size(); index++) {
                sheet.setColumnWidth(index, 20 * 256);
                // 孔位、节点及线号按文本输入，保留前导零与组合编号。
                if (index != 0 && index != 7) {
                    sheet.setDefaultColumnStyle(index, textStyle);
                }
                var cell = header.createCell(index);
                cell.setCellValue(HEADERS.get(index));
                cell.setCellStyle(headerStyle);
            }
            sheet.createFreezePane(0, 1);
            workbook.write(output);
        }
    }
}
