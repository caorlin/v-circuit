package com.forcartech.common.handler.excel;

import com.alibaba.excel.write.handler.RowWriteHandler;
import com.alibaba.excel.write.handler.context.RowWriteHandlerContext;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.util.HashMap;
import java.util.Map;

/**
 * Excel 导出通用样式处理器。
 *
 * <p>一套样式同时作用于所有导出（线束接线表 / 对插关系 / 电器清单等），因此样式取自项目
 * 已有的设计模板口径，而不是绑定某一张表的列宽：</p>
 * <ul>
 *     <li><b>表头</b>：浅蓝灰底（{@value #HEADER_FILL_RGB_HEX}）+ 宋体 11 加粗 + 水平垂直居中
 *         + 自动换行 + 四边细黑框，行高 {@value #HEADER_ROW_HEIGHT_PT} 磅（对应模板的 36px）；</li>
 *     <li><b>数据行</b>：四边细黑框 + 水平垂直居中，不加粗、不填充、不额外设行高（保持默认，长文本自适应）；</li>
 *     <li><b>列宽</b>：按「表头 + 单元格<b>按显示格式渲染后</b>的文本」最长值自适应，中日韩字符按 2 个字符宽计，
 *         并做 {@value #MIN_COLUMN_WIDTH_CHARS}~{@value #MAX_COLUMN_WIDTH_CHARS} 字符的钳制。</li>
 * </ul>
 *
 * <p><b>为什么自定义 HEX 填充色必须走 POI 原生 {@link CellStyle}</b>：EasyExcel 的
 * {@code WriteCellStyle#setFillForegroundColor} 只接受 {@code IndexedColors} 枚举，
 * 装不下模板里的自定义色值；导出为 xlsx（SXSSF）时可安全使用 {@link XSSFColor}。</p>
 *
 * <p><b>为什么列宽必须按「显示文本」算</b>：{@code LocalDateTime} 落盘是日期序列号
 * （如 {@code 46307.40400462963}，17 位），按原始值算宽度只能得到 17 字符，而实际渲染成
 * {@code 2026-10-12 09:41:46}（19 位）—— 列宽不足时 Excel 会把整列显示成 {@code #########}。
 * 因此这里用 {@link DataFormatter} 先按单元格的数字格式渲染出真实展示文本再量宽。</p>
 *
 * <p><b>样式缓存</b>：Excel 单个工作簿的单元格样式数量有上限（约 64000），逐单元格新建样式会写爆；
 * 这里按 {@link Workbook} 缓存表头样式，数据行样式再按原单元格的数字格式分档缓存，
 * 多 sheet 共享同一工作簿时只建一次。</p>
 *
 * <p>用法：{@code EasyExcel.write(...).registerWriteHandler(new ExcelStyleWriteHandler()).build()}</p>
 *
 * @author zyj
 * @date 2026/10/12
 */
public class ExcelStyleWriteHandler implements RowWriteHandler {

    /**
     * 表头填充色（浅蓝灰，取自设计模板）
     */
    public static final String HEADER_FILL_RGB_HEX = "B4C7DC";

    /**
     * 表头填充色的 RGB 分量
     */
    private static final byte[] HEADER_FILL_RGB = {(byte) 0xB4, (byte) 0xC7, (byte) 0xDC};

    /**
     * 表头行高（磅），对应模板的 36px（px × 0.75）
     */
    private static final float HEADER_ROW_HEIGHT_PT = 27F;

    /**
     * 表头字体名（与模板一致）
     */
    private static final String HEADER_FONT_NAME = "宋体";

    /**
     * 表头字号（磅）
     */
    private static final short HEADER_FONT_SIZE_PT = 11;

    /**
     * 边框色（黑）
     */
    private static final byte[] BORDER_RGB = {(byte) 0x00, (byte) 0x00, (byte) 0x00};

    /**
     * 列宽下限（字符数），避免短表头把列压得过窄
     */
    private static final int MIN_COLUMN_WIDTH_CHARS = 8;

    /**
     * 列宽上限（字符数），避免超长文本把列撑爆
     */
    private static final int MAX_COLUMN_WIDTH_CHARS = 40;

    /**
     * Excel 列宽硬上限（字符数），POI 传入值不能超过它
     */
    private static final int EXCEL_MAX_COLUMN_WIDTH_CHARS = 255;

    /**
     * 单元格内容两侧留白（字符数）
     */
    private static final int COLUMN_WIDTH_PADDING = 2;

    /**
     * Excel「常规」数字格式索引；数据行复制原有格式时用它判断是否需要显式设置格式
     */
    private static final short GENERAL_FORMAT = 0;

    /**
     * 中日韩等全角字符的起始码点：大于它按 2 个字符宽估算
     */
    private static final char FULL_WIDTH_CHAR_START = 0x2E80;

    /**
     * 表头样式（按工作簿缓存），仅在表头行复用
     */
    private CellStyle headerStyle;

    /**
     * 数据行样式缓存（按 dataFormat 索引区分）。
     *
     * <p>必须保留单元格原有的数字格式：EasyExcel 会把 {@code LocalDateTime} 以日期序列号 +
     * {@code yyyy-MM-dd HH:mm:ss} 格式写入，若整行套用「常规」样式的数据行样式，日期格式会被冲掉，
     * 单元格将显示成 {@code 46307.404} 这类序列号。</p>
     */
    private final Map<Short, CellStyle> bodyStyleByFormat = new HashMap<>();

    /**
     * 样式缓存所属的工作簿，切换工作簿（多 sheet 场景为同一个）时重建缓存
     */
    private Workbook cachedWorkbook;

    /**
     * 各列已采纳的最大字符宽度（列索引 → 字符数），用于列宽按需增长
     */
    private final Map<Integer, Integer> columnWidthChars = new HashMap<>();

    /**
     * 按单元格数字格式渲染出「实际显示文本」的格式化器（日期 / 百分比 / 金额等），列宽须按它量宽
     */
    private final DataFormatter dataFormatter = new DataFormatter();

    @Override
    public void afterRowDispose(RowWriteHandlerContext context) {
        Row row = context.getRow();
        if (row == null) {
            return;
        }
        boolean head = Boolean.TRUE.equals(context.getHead());
        Sheet sheet = row.getSheet();
        Workbook workbook = sheet.getWorkbook();
        CellStyle headerStyle = head ? headerStyleOf(workbook) : null;
        int firstCellNum = row.getFirstCellNum();
        int lastCellNum = row.getLastCellNum();
        for (int columnIndex = firstCellNum; columnIndex >= 0 && columnIndex < lastCellNum; columnIndex++) {
            Cell cell = row.getCell(columnIndex);
            if (cell == null) {
                continue;
            }
            //整行统一套用样式：行级回调在默认样式策略之后执行，不会被覆盖；
            //数据行保留原有数字格式（日期等），否则 LocalDateTime 会退化成序列号显示
            cell.setCellStyle(head ? headerStyle : bodyStyleFor(workbook, cell));
            //列宽按「显示文本」量宽：日期序列号 17 位、渲染成日期串 19 位，按前者算会撑不开列（Excel 显示成 #########）
            updateColumnWidth(sheet, columnIndex, displayWidth(dataFormatter.formatCellValue(cell)));
        }
        if (head) {
            //仅表头设固定行高，数据行保持默认（长文本可自适应，避免压字）
            row.setHeightInPoints(HEADER_ROW_HEIGHT_PT);
        }
    }

    /**
     * 工作簿切换时重建样式缓存（多 sheet 共享同一工作簿，只建一次）。
     *
     * @param workbook 当前工作簿
     */
    private void ensureWorkbook(Workbook workbook) {
        if (cachedWorkbook != workbook) {
            cachedWorkbook = workbook;
            headerStyle = null;
            bodyStyleByFormat.clear();
            columnWidthChars.clear();
        }
    }

    /**
     * 取表头样式（按工作簿缓存，避免写爆样式上限）。
     *
     * @param workbook 当前工作簿
     * @return 表头样式
     */
    private CellStyle headerStyleOf(Workbook workbook) {
        ensureWorkbook(workbook);
        if (headerStyle == null) {
            headerStyle = buildHeaderStyle(workbook);
        }
        return headerStyle;
    }

    /**
     * 取数据行样式，并保留单元格原有的数字格式（日期 / 百分比 / 自定义格式等）。
     *
     * @param workbook 当前工作簿
     * @param cell     目标单元格（覆盖前读取其数据格式）
     * @return 数据行样式
     */
    private CellStyle bodyStyleFor(Workbook workbook, Cell cell) {
        ensureWorkbook(workbook);
        CellStyle origin = cell.getCellStyle();
        short dataFormat = origin == null ? GENERAL_FORMAT : origin.getDataFormat();
        return bodyStyleByFormat.computeIfAbsent(dataFormat, format -> {
            CellStyle style = buildBodyStyle(workbook);
            if (format != GENERAL_FORMAT) {
                style.setDataFormat(format);
            }
            return style;
        });
    }

    /**
     * 构建表头样式：浅蓝灰底 + 宋体加粗 + 居中 + 自动换行 + 四边细黑框。
     *
     * @param workbook 当前工作簿
     * @return 表头样式
     */
    private CellStyle buildHeaderStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setFillForegroundColor(new XSSFColor(HEADER_FILL_RGB, null));
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        applyThinBorder(style, workbook);

        Font font = workbook.createFont();
        font.setFontName(HEADER_FONT_NAME);
        font.setFontHeightInPoints(HEADER_FONT_SIZE_PT);
        font.setBold(true);
        style.setFont(font);
        return style;
    }

    /**
     * 构建数据行样式：四边细黑框 + 居中，不加粗不填充。
     *
     * @param workbook 当前工作簿
     * @return 数据行样式
     */
    private CellStyle buildBodyStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        applyThinBorder(style, workbook);
        return style;
    }

    /**
     * 应用四边细黑边框。
     *
     * <p>POI 的 {@link CellStyle} 接口上边框颜色只有 {@code short} 索引色重载（{@code setBorderTopColor(short)}），
     * 传自定义色必须落到 {@link XSSFCellStyle}；导出 xlsx 时样式实例即 XSSFCellStyle。</p>
     *
     * @param style    目标样式
     * @param workbook 当前工作簿
     */
    private void applyThinBorder(CellStyle style, Workbook workbook) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        if (style instanceof XSSFCellStyle xssfStyle) {
            XSSFColor borderColor = new XSSFColor(BORDER_RGB, null);
            xssfStyle.setTopBorderColor(borderColor);
            xssfStyle.setBottomBorderColor(borderColor);
            xssfStyle.setLeftBorderColor(borderColor);
            xssfStyle.setRightBorderColor(borderColor);
        }
    }

    /**
     * 按文本长度递增列宽（只在变宽时调用，避免无效写）。
     *
     * @param sheet       目标 sheet
     * @param columnIndex 列索引
     * @param charWidth   当前单元格的字符宽度
     */
    private void updateColumnWidth(Sheet sheet, int columnIndex, int charWidth) {
        if (columnIndex < 0) {
            return;
        }
        Integer previous = columnWidthChars.get(columnIndex);
        if (previous != null && previous >= charWidth) {
            return;
        }
        columnWidthChars.put(columnIndex, charWidth);
        int chars = Math.min(MAX_COLUMN_WIDTH_CHARS, Math.max(MIN_COLUMN_WIDTH_CHARS, charWidth + COLUMN_WIDTH_PADDING));
        sheet.setColumnWidth(columnIndex, Math.min(EXCEL_MAX_COLUMN_WIDTH_CHARS, chars) * 256);
    }

    /**
     * 估算文本显示宽度：中日韩等全角字符按 2 个字符宽计。
     *
     * @param text 文本
     * @return 字符宽度
     */
    private int displayWidth(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += text.charAt(i) > FULL_WIDTH_CHAR_START ? 2 : 1;
        }
        return width;
    }
}
