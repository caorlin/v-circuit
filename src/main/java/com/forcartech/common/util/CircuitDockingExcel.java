package com.forcartech.common.util;

import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

import static com.forcartech.common.constant.CircuitConstant.DOCKING_CONNECTOR_SYMBOL;
import static com.forcartech.common.constant.ExcelConstant.CIRCUIT_DOCKING_PLUGIN_TABLE_SHEET_NAME;

/** 对插关系导入模板，与 CircuitDockingPlugin 的前五列保持一致。 */
public final class CircuitDockingExcel {
    private CircuitDockingExcel() { }

    public static void writeTemplate(OutputStream output) throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet(CIRCUIT_DOCKING_PLUGIN_TABLE_SHEET_NAME);
            var textStyle = workbook.createCellStyle();
            textStyle.setDataFormat(workbook.createDataFormat().getFormat("@"));
            var font = workbook.createFont();
            font.setBold(true);
            var headerStyle = workbook.createCellStyle();
            headerStyle.setFont(font);
            var header = sheet.createRow(0);
            var headers = List.of("线束名称A", "插件A", "连接符", "线束名称B", "插件B");
            for (int index = 0; index < headers.size(); index++) {
                sheet.setColumnWidth(index, 20 * 256);
                sheet.setDefaultColumnStyle(index, textStyle);
                var cell = header.createCell(index);
                cell.setCellValue(headers.get(index));
                cell.setCellStyle(headerStyle);
            }
            // 不预填占位数据行，避免用户原样导入模板时产生空关系；连接符由导入逻辑兜底。
            var helper = sheet.getDataValidationHelper();
            var validation = helper.createValidation(helper.createExplicitListConstraint(
                    new String[]{DOCKING_CONNECTOR_SYMBOL}), new CellRangeAddressList(1, 1_048_575, 2, 2));
            validation.setEmptyCellAllowed(true);
            validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
            validation.setShowErrorBox(true);
            validation.createErrorBox("连接符固定", "连接符只能填写《，也可留空由系统补全。");
            validation.setShowPromptBox(true);
            validation.createPromptBox("连接符固定", "可留空，导入时自动使用《。");
            sheet.addValidationData(validation);
            sheet.createFreezePane(0, 1);
            workbook.write(output);
        }
    }
}
