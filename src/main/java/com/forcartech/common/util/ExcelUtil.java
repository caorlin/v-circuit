package com.forcartech.common.util;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.EasyExcelFactory;
import com.alibaba.excel.ExcelReader;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.alibaba.excel.exception.ExcelDataConvertException;
import com.alibaba.excel.read.metadata.ReadSheet;
import com.alibaba.excel.write.metadata.WriteSheet;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.handler.excel.ExcelStyleWriteHandler;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;

import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

/**
 * @author zyj
 * @date 2026/7/16 13:48
 * @description
 */
@Slf4j
public class ExcelUtil {

    /**
     * Excel sheet 名长度上限（Excel 硬约束）
     */
    private static final int MAX_SHEET_NAME_LENGTH = 31;

    /**
     * sheet 名清洗后为空时的回落名称
     */
    private static final String DEFAULT_SHEET_NAME = "Sheet";

    /**
     * Excel sheet 名不允许包含的字符：\ / ? * [ ] :
     */
    private static final Pattern ILLEGAL_SHEET_NAME_CHARS = Pattern.compile("[\\\\/*?\\[\\]:]");

    private ExcelUtil() {
    }

    /**
     * 获取 Excel 文件中全部的 sheetName
     *
     * @param inputStream 文件输入流
     * @return sheetNames
     */
    public static List<String> getSheetNameList(InputStream inputStream) {
        try (ExcelReader excelReader = EasyExcelFactory.read(inputStream).build()) {
            List<ReadSheet> readSheets = excelReader.excelExecutor().sheetList();
            return readSheets.stream().map(ReadSheet::getSheetName).toList();
        }
    }

    /**
     * 读取 Excel 所有 Sheet 的数据（泛型，需指定映射类）
     *
     * @param inputStream 文件输入流
     * @param clazz       数据映射类
     * @param <T>         数据类型
     * @return Map<Sheet名称, 数据列表>
     */
    public static <T> Map<String, List<T>> readAllSheets(InputStream inputStream, Class<T> clazz) {
        Map<String, List<T>> result = new LinkedHashMap<>();
        try (ExcelReader excelReader = EasyExcelFactory.read(inputStream).build()) {
            List<ReadSheet> sheets = excelReader.excelExecutor().sheetList();
            for (ReadSheet sheetMeta : sheets) {
                String sheetName = sheetMeta.getSheetName();
                List<T> sheetData = new ArrayList<>();
                ReadSheet readSheet = EasyExcelFactory.readSheet(sheetName)
                        .head(clazz)
                        .registerReadListener(new AnalysisEventListener<T>() {
                            @Override
                            public void invoke(T data, AnalysisContext context) {
                                sheetData.add(data);
                            }

                            @Override
                            public void doAfterAllAnalysed(AnalysisContext context) {
                                sheetData.add(null);
                            }
                        })
                        .build();
                excelReader.read(readSheet);
                result.put(sheetName, sheetData);
            }
        }
        return result;
    }

    /**
     * 读取 Excel 所有 Sheet 的数据（无模型，返回 List<List<String>>）
     *
     * @param inputStream 文件输入流
     * @return Map<Sheet名称, 行数据>
     */
    public static Map<String, List<List<String>>> readAllSheetsNoModel(InputStream inputStream) {
        Map<String, List<List<String>>> result = new LinkedHashMap<>();
        try (ExcelReader excelReader = EasyExcelFactory.read(inputStream).build()) {
            List<ReadSheet> sheets = excelReader.excelExecutor().sheetList();
            for (ReadSheet sheetMeta : sheets) {
                String sheetName = sheetMeta.getSheetName();
                List<List<String>> sheetData = new ArrayList<>();
                ReadSheet readSheet = EasyExcelFactory.readSheet(sheetName)
                        .registerReadListener(new AnalysisEventListener<Map<Integer, String>>() {
                            @Override
                            public void invoke(Map<Integer, String> row, AnalysisContext context) {
                                sheetData.add(new ArrayList<>(row.values()));
                            }

                            @Override
                            public void doAfterAllAnalysed(AnalysisContext context) {
                                sheetData.add(null);
                            }
                        })
                        .build();
                excelReader.read(readSheet);
                result.put(sheetName, sheetData);
            }
        }
        return result;
    }

    /**
     * 根据Sheet名称获取数据
     *
     * @param inputStream 文件输入流
     * @param sheetName   Sheet名称
     * @param clazz       数据映射类
     * @param <T>         数据类型
     * @return
     * @throws Exception
     */
    public static <T> List<T> getDataBySheetName(InputStream inputStream, String sheetName, Class<T> clazz) {
        return EasyExcelFactory.read(inputStream).sheet(sheetName).head(clazz).doReadSync();
    }

    /**
     * 根据Sheet名称获取数据，并把真实Excel行号回填到每行对象上
     *
     * @param inputStream 文件输入流
     * @param sheetName   Sheet名称
     * @param clazz       数据映射类（该类需有带 @ExcelIgnore 的行号字段）
     * @param rowNoSetter 行号回填函数，一般传 XxxDTO::setRowNo
     * @param <T>         数据类型
     * @return 数据行（顺序与表格一致）；读不到返回空列表
     */
    public static <T> List<T> readSheetWithRowNo(InputStream inputStream, String sheetName, Class<T> clazz,
                                                 BiConsumer<T, Integer> rowNoSetter) {
        List<T> result = new ArrayList<>();
        EasyExcel.read(inputStream, clazz, new AnalysisEventListener<T>() {
            @Override
            public void invoke(T data, AnalysisContext context) {
                if (rowNoSetter != null && data != null) {
                    //行号取读取上下文里的物理行号；不能用「列表下标 + 2」推算 ——
                    //EasyExcel 默认 ignoreEmptyRow=true 会跳过整行为空的行，跳过之后下标会前漂
                    rowNoSetter.accept(data, context.readRowHolder().getRowIndex() + 1);
                }
                result.add(data);
            }

            @Override
            public void doAfterAllAnalysed(AnalysisContext context) {
                //无需收尾处理
            }

            @Override
            public void onException(Exception exception, AnalysisContext context) throws Exception {
                //单元格转换失败不该炸掉整个读取：记下行列后跳过该行，继续读下一行
                if (exception instanceof ExcelDataConvertException e) {
                    Integer rowIndex = e.getRowIndex();
                    Integer columnIndex = e.getColumnIndex();
                    log.warn("Excel 读取跳过第 {} 行第 {} 列,转换失败,value={}",
                            rowIndex == null ? -1 : rowIndex + 1,
                            columnIndex == null ? -1 : columnIndex + 1,
                            e.getCellData() == null ? null : e.getCellData().getStringValue());
                    return;
                }
                //非转换异常照旧抛出，避免把文件损坏之类的真问题吞掉
                throw exception;
            }
        }).sheet(sheetName).headRowNumber(1).doRead();
        return result;
    }

    /**
     * 设置附件下载响应头。
     * <p>与既有导出实现逐字一致：Content-Type 为 {@code application/octet-stream}，
     * 字符编码为 {@code UTF-8}，Content-Disposition 为 {@code attachment;filename=...}；
     * 文件名按 UTF-8 做 URL 编码，避免中文文件名在浏览器端乱码。</p>
     * <p>公开此方法供 Excel 导出与普通文件流式下载复用。</p>
     *
     * @param response 响应对象
     * @param fileName 原始文件名（如 {@code 电器清单.xlsx}），内部自动 URL 编码
     * @author zyj
     * @date 2026/10/10
     * @description 设置附件下载响应头
     */
    public static void setAttachmentHeader(HttpServletResponse response, String fileName) {
        //文件名按 UTF-8 做 URL 编码，避免中文文件名乱码
        String encodedName = URLEncoder.encode(fileName, StandardCharsets.UTF_8);
        //响应头三项，与既有导出实现逐字一致
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment;filename=" + encodedName);
    }

    /**
     * 导出单个 sheet 到响应体（流式写，供浏览器下载）。
     * <p>sheet 名 = 文件名去掉扩展名后清洗（为空自动回落 {@value #DEFAULT_SHEET_NAME}）。</p>
     *
     * @param response  响应对象
     * @param fileName  下载文件名（如 {@code 电器清单.xlsx}）
     * @param headClazz 表头映射类
     * @param data      数据列表，为 {@code null} 时按空列表处理（仅输出表头行）
     * @param <T>       数据类型
     * @author zyj
     * @date 2026/10/10
     * @description 导出单个 sheet 到响应体
     */
    public static <T> void exportToResponse(HttpServletResponse response, String fileName, Class<T> headClazz, String sheetName,
                                            List<T> data) {
        //空数据按空列表处理，只输出表头行，避免 NPE
        List<T> rows = data == null ? List.of() : data;
        //sheet 名 = 文件名去扩展名后清洗（为空自动回落）
        sheetName = sanitizeSheetName(removeExtension(sheetName), null);
        log.info("开始导出 Excel（单 sheet）,fileName={},sheetName={},rowSize={}", fileName, sheetName, rows.size());

        ExcelWriter excelWriter = null;
        try {
            //响应头：附件下载
            setAttachmentHeader(response, fileName);
            //一次 write 打开输出流，写一个 sheet，最后统一 finish
            excelWriter = EasyExcel.write(response.getOutputStream(), headClazz)
                    .registerWriteHandler(new ExcelStyleWriteHandler())
                    .build();
            WriteSheet writeSheet = EasyExcel.writerSheet(0, sheetName).build();
            excelWriter.write(rows, writeSheet);
            log.info("导出 Excel（单 sheet）成功,fileName={},sheetName={}", fileName, sheetName);
        } catch (Exception e) {
            log.error("导出 Excel（单 sheet）失败,fileName={}", fileName, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "文件导出失败");
        } finally {
            finishQuietly(excelWriter, fileName);
        }
    }

    /**
     * 导出多个 sheet 到响应体（流式写，供浏览器下载）。
     * <p>严格保持 {@code sheetDataMap} 的迭代顺序（调用方通常传 {@link LinkedHashMap}）；
     * sheet 名用 {@link #sanitizeSheetName(String, Set)} 清洗并按出现顺序去重；
     * value 为 {@code null} 或空列表时仍写出该 sheet（仅表头行）。</p>
     *
     * @param response     响应对象
     * @param fileName     下载文件名（如 {@code 电器清单.xlsx}）
     * @param headClazz    表头映射类
     * @param sheetDataMap Map&lt;sheet 名, 该 sheet 数据&gt;；为空（{@code null} 或无元素）时仅设置响应头、不写内容
     * @param <T>          数据类型
     * @author zyj
     * @date 2026/10/10
     * @description 导出多个 sheet 到响应体
     */
    public static <T> void exportToResponse(HttpServletResponse response, String fileName, Class<T> headClazz,
                                            Map<String, List<T>> sheetDataMap) {
        //空 map：仅设置响应头，不写内容
        if (CollUtil.isEmpty(sheetDataMap)) {
            log.warn("导出 Excel（多 sheet）参数为空,仅设置响应头,fileName={}", fileName);
            setAttachmentHeader(response, fileName);
            return;
        }

        log.info("开始导出 Excel（多 sheet）,fileName={},sheetSize={}", fileName, sheetDataMap.size());

        ExcelWriter excelWriter = null;
        try {
            //响应头：附件下载
            setAttachmentHeader(response, fileName);
            //一次 write 打开输出流，多次 writer.write 写多个 sheet，最后统一 finish
            excelWriter = EasyExcel.write(response.getOutputStream(), headClazz)
                    .registerWriteHandler(new ExcelStyleWriteHandler())
                    .build();

            //已使用的 sheet 名，用于同名去重；按传入顺序处理（调用方传 LinkedHashMap）
            Set<String> usedSheetNames = new LinkedHashSet<>();
            int sheetIndex = 0;
            for (Map.Entry<String, List<T>> entry : sheetDataMap.entrySet()) {
                //sheet 名 = 原始 key 清洗 + 去重（满足 Excel 约束；key 为 null/空白时回落）
                String sheetName = sanitizeSheetName(entry.getKey(), usedSheetNames);
                //空 sheet 也要写出（仅表头行），保证每个原始 key 都有对应 sheet；传给 EasyExcel 的必须是空列表而非 null
                List<T> rows = entry.getValue() == null ? List.of() : entry.getValue();

                WriteSheet writeSheet = EasyExcel.writerSheet(sheetIndex, sheetName).build();
                excelWriter.write(rows, writeSheet);
                sheetIndex++;
            }

            log.info("导出 Excel（多 sheet）成功,fileName={},sheetSize={}", fileName, sheetIndex);
        } catch (Exception e) {
            log.error("导出 Excel（多 sheet）失败,fileName={}", fileName, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "文件导出失败");
        } finally {
            finishQuietly(excelWriter, fileName);
        }
    }

    /**
     * 清洗并去重 Excel sheet 名称，使其满足 Excel 的硬约束。
     * <p>处理规则：</p>
     * <ol>
     *     <li>去除不允许包含的字符：{@code \ / ? * [ ] :}；</li>
     *     <li>去除首尾空白；清洗后为空时回落到 {@value #DEFAULT_SHEET_NAME}；</li>
     *     <li>截断到 31 个字符以内（Excel sheet 名上限）；</li>
     *     <li>与 {@code usedNames} 中的名称去重，同名则追加 {@code (n)} 后缀，
     *         追加后仍保证不超过 31 个字符。</li>
     * </ol>
     *
     * @param rawName   原始清单名称，可为空
     * @param usedNames 已使用的 sheet 名称集合，会写入最终名称；可为 null（此时不做去重）
     * @return 清洗且唯一（相对 {@code usedNames}）的 sheet 名称
     */
    public static String sanitizeSheetName(String rawName, Set<String> usedNames) {
        //1.清洗非法字符并去除首尾空白
        String baseName = StrUtil.isBlank(rawName)
                ? ""
                : ILLEGAL_SHEET_NAME_CHARS.matcher(rawName).replaceAll("").trim();

        //2.空名回落
        if (StrUtil.isBlank(baseName)) {
            baseName = DEFAULT_SHEET_NAME;
        }

        //3.长度限制（Excel sheet 名上限 31 字符）
        baseName = truncate(baseName, MAX_SHEET_NAME_LENGTH);

        //4.去重（同名追加 (n) 后缀，追加后仍需满足长度上限）
        if (CollUtil.isEmpty(usedNames)) {
            if (usedNames != null) {
                usedNames.add(baseName);
            }
            return baseName;
        }

        String sheetName = baseName;
        int suffix = 2;
        while (usedNames.contains(sheetName)) {
            String suffixStr = "(" + suffix + ")";
            sheetName = truncate(baseName, MAX_SHEET_NAME_LENGTH - suffixStr.length()) + suffixStr;
            suffix++;
        }
        usedNames.add(sheetName);
        return sheetName;
    }

    /**
     * 安静地关闭 ExcelWriter，避免流悬挂；finish 自身的异常不得覆盖主流程异常
     *
     * @param excelWriter Excel 写入器，可为 null
     * @param fileName    文件名，仅用于日志
     */
    private static void finishQuietly(ExcelWriter excelWriter, String fileName) {
        if (ObjectUtil.isNotNull(excelWriter)) {
            try {
                excelWriter.finish();
            } catch (Exception finishException) {
                log.error("关闭 ExcelWriter 失败,fileName={}", fileName, finishException);
            }
        }
    }

    /**
     * 去除文件名扩展名；入参为空时原样返回，无扩展名时原样返回
     *
     * @param fileName 原始文件名
     * @return 去扩展名后的名称
     */
    private static String removeExtension(String fileName) {
        if (StrUtil.isBlank(fileName)) {
            return fileName;
        }
        int dotIndex = fileName.lastIndexOf('.');
        return dotIndex > 0 ? fileName.substring(0, dotIndex) : fileName;
    }

    /**
     * 将字符串截断到指定长度；为 null 时返回空串，长度非正时返回空串
     *
     * @param value     原始字符串
     * @param maxLength 最大长度
     * @return 截断后的字符串
     */
    private static String truncate(String value, int maxLength) {
        if (value == null || maxLength <= 0) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}