package com.forcartech.common.util;

import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 原理图图纸编号名单的固定 Excel 格式。 */
public final class PinNodeExcel {
    private static final String HEADER = "图纸编号";

    private PinNodeExcel() {
    }

    public static List<String> read(InputStream input) throws IOException {
        try (var workbook = WorkbookFactory.create(input)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "Excel 没有工作表");
            }
            var formatter = new DataFormatter(Locale.ROOT);
            formatter.setUseCachedValuesForFormulaCells(true);
            var sheet = workbook.getSheetAt(0);
            Row header = sheet.getRow(0);
            if (header == null || !HEADER.equals(format(header.getCell(0), formatter))) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR,
                        "第一个工作表的 A1 必须为「图纸编号」，请使用图纸编号导入模板");
            }

            Set<String> codes = new LinkedHashSet<>();
            for (Row row : sheet) {
                if (row.getRowNum() > 0) {
                    addCode(row.getCell(0), formatter, codes);
                }
            }
            if (codes.isEmpty()) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "Excel 未包含图纸编号");
            }
            return List.copyOf(codes);
        }
    }

    public static void writeTemplate(OutputStream output) throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet(HEADER);
            var textStyle = workbook.createCellStyle();
            textStyle.setDataFormat(workbook.createDataFormat().getFormat("@"));
            // 整列预设文本格式，输入编号时保留前导零。
            sheet.setDefaultColumnStyle(0, textStyle);
            sheet.setColumnWidth(0, 24 * 256);
            sheet.createRow(0).createCell(0).setCellValue(HEADER);
            workbook.write(output);
        }
    }

    private static void addCode(Cell cell, DataFormatter formatter, Set<String> codes) {
        if (cell == null) {
            return;
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.ERROR || type == CellType.BOOLEAN) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "第 " + (cell.getRowIndex() + 1) + " 行图纸编号格式有误");
        }
        String code = format(cell, formatter);
        if (!code.isEmpty()) {
            codes.add(code.toUpperCase(Locale.ROOT));
        }
    }

    private static String format(Cell cell, DataFormatter formatter) {
        // 使用 Excel 显示值，数字格式中的前导零也能保留。
        return formatter.formatCellValue(cell).strip();
    }
}
