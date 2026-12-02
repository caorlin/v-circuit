package com.forcartech.common.util;

import com.forcartech.model.enums.FileTypeEnum;
import org.apache.tika.Tika;
import org.apache.tika.mime.MimeTypeException;
import org.apache.tika.mime.MimeTypes;

import java.io.IOException;
import java.io.InputStream;

/**
 * 文件类型判断工具
 *
 * @author zyj
 */
public class FileTypeUtil {

    private static final Tika TIKA = new Tika();

    /**
     * 从文件流检测真实 MIME 类型
     */
    public static String detectMimeType(InputStream inputStream) throws IOException {
        return TIKA.detect(inputStream);
    }

    /**
     * 从字节数组检测
     */
    public static String detectMimeType(byte[] data) {
        return TIKA.detect(data);
    }

    /**
     * 从文件名检测（猜测，基于扩展名）
     */
    public static String guessMimeTypeFromName(String filename) {
        return TIKA.detect(filename);
    }

    /**
     * 判断是否为压缩包（zip/rar/7z/tar/gz 等）
     */
    public static boolean isArchive(InputStream inputStream) throws IOException {
        String mime = detectMimeType(inputStream);
        return isArchiveMime(mime);
    }

    /**
     * 根据 MIME 字符串判断是否为压缩包
     */
    public static boolean isArchiveMime(String mimeType) {
        if (mimeType == null) {
            return false;
        }
        // 取基础类型（截断 ; 后面的参数）
        String baseType = mimeType.split(";")[0].trim().toLowerCase();
        return "application/zip".equals(baseType)
                || "application/x-rar-compressed".equals(baseType)
                || "application/x-7z-compressed".equals(baseType)
                || "application/x-tar".equals(baseType)
                || "application/gzip".equals(baseType)
                || "application/x-bzip2".equals(baseType)
                || "application/x-xz".equals(baseType);
    }

    /**
     * 获取常见文件扩展名（根据 MIME 类型）
     */
    public static String getExtension(String mimeType) {
        try {
            return MimeTypes.getDefaultMimeTypes().forName(mimeType).getExtension();
        } catch (MimeTypeException e) {
            return ".bin";
        }
    }

    /**
     * 获取文件上传类型
     *
     * @param mimeType mimeType
     */
    public static FileTypeEnum getFileUploadType(String mimeType) {
        //判断是否为压缩包
        if (isArchiveMime(mimeType)) {
            return FileTypeEnum.ARCHIVE;
        }

        String extension = getExtension(mimeType);
        String fileUploadType = extension.substring(extension.indexOf(".") + 1);
        return FileTypeEnum.getByType(fileUploadType);
    }
}