package com.forcartech.common.util;

import cn.hutool.core.io.FileUtil;
import lombok.Getter;
import org.opendataloader.pdf.api.Config;
import org.opendataloader.pdf.api.OpenDataLoaderPDF;

import java.io.File;

/**
 * @author zyj
 * @date 2026/7/8 13:48
 * @description
 */
public class FileTableExtractUtils {
    /**
     * 默认临时文件夹路径
     */
    @Getter
    private static final String DEFAULT_TABLE_DATA_TEMP_FOLDER = FileUtil.getTmpDirPath() + "opendataloader";

    private FileTableExtractUtils() {

    }

    /**
     * 提取文件表格
     *
     * @param tableDataOutputFolder 表格数据输出文件夹
     * @param extratFile            提取文件
     * @return 解析结果输出文件夹
     * @throws Exception
     */
    public static String extractFileTable(String tableDataOutputFolder, File extratFile) throws Exception {
        try {
            //opendataloader解析
            Config config = new Config();
            config.setOutputFolder(tableDataOutputFolder);
            config.setGenerateJSON(true);
            config.setTableMethod(Config.TABLE_METHOD_DEFAULT);
            config.setReadingOrder(Config.READING_ORDER_OFF);
            config.setHybrid(Config.HYBRID_OFF);
            // 关闭不需要的输出格式，减少IO
            config.setGenerateMarkdown(false);
            config.setGenerateHtml(false);
            config.setGenerateText(false);
            config.setGenerateTaggedPDF(false);
            // 关闭图片输出，跳过WCAG对比度分析
            config.setImageOutput(Config.IMAGE_OUTPUT_OFF);
            // 多线程并行解析
            config.setThreads(4);

            config.setIncludeHeaderFooter(true);
            config.setDetectStrikethrough(true);

            OpenDataLoaderPDF.processFile(FileUtil.getAbsolutePath(extratFile), config);
            return config.getOutputFolder();
        } finally {
            OpenDataLoaderPDF.shutdown();
        }
    }
}
