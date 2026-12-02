package com.forcartech.common.manager;

import cn.hutool.core.util.ObjectUtil;
import io.minio.*;
import io.minio.errors.MinioException;
import io.minio.http.Method;
import io.minio.messages.Item;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * @author zyj
 * @date 2026/7/2 14:36
 * @description
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class MinioManager {
    @Value("${minio.bucketName}")
    private String bucketName;

    private final MinioClient minioClient;

    /**
     * 生成对象存储键（storage_key）
     * 格式：{vehicleModelId}/{userId}/{fileId}/{uuid}.{ext}
     */
    public String generateStorageKey(Long projectId, Long vehicleModelId, Long userId, Long fileId, String originalFilename) {
        String ext = "";
        if (originalFilename != null && originalFilename.contains(".")) {
            ext = originalFilename.substring(originalFilename.lastIndexOf("."));
        }
        return String.format("%d/%d/%d/%d/%s%s", projectId, vehicleModelId, userId, fileId, UUID.randomUUID().toString().replace("-", ""), ext);
    }

    /**
     * 为解压文件生成存储键
     * 基于压缩包的 storageKey + 内部相对路径
     */
    public String generateExtractedKey(String archiveStorageKey, String relativePath) {
        // 去掉压缩包后缀，作为目录前缀
        int dotIndex = archiveStorageKey.lastIndexOf('.');
        String basePath = dotIndex > 0 ? archiveStorageKey.substring(0, dotIndex) : archiveStorageKey;
        return basePath + "/" + relativePath;
    }

    /**
     * 为解压文件生成存储键
     * 基于解析文件的 storageKey + 内部相对路径
     */
    public String generateParseResultKey(String parseStorageKey, String relativePath) {
        // 去掉压缩包后缀，作为目录前缀
        int dotIndex = parseStorageKey.lastIndexOf('.');
        String basePath = dotIndex > 0 ? parseStorageKey.substring(0, dotIndex) : parseStorageKey;
        return basePath + "/" + relativePath;
    }

    /**
     * 上传文件（通过 MultipartFile）
     *
     * @return 上传成功的 storageKey
     */
    public String uploadFile(MultipartFile file, Long projectId, Long vehicleModelId, Long userId, Long fileId) throws Exception {
        String storageKey = generateStorageKey(projectId, vehicleModelId, userId, fileId, file.getOriginalFilename());
        try (InputStream inputStream = file.getInputStream()) {
            putObject(storageKey, inputStream, file.getSize(), file.getContentType());
        }
        return storageKey;
    }

    /**
     * 上传文件（通过 InputStream）
     *
     * @param storageKey  已生成的存储键
     * @param inputStream 文件流
     * @param fileSize    文件大小
     * @param contentType MIME类型
     */
    public void uploadFile(String storageKey, InputStream inputStream, long fileSize, String contentType) throws Exception {
        putObject(storageKey, inputStream, fileSize, contentType);
    }

    /**
     * 获取文件的预签名下载URL（默认10分钟有效）
     */
    public String getPresignedUrl(String storageKey) throws Exception {
        return getPresignedUrl(storageKey, 10, TimeUnit.MINUTES);
    }

    /**
     * 获取文件的预签名下载URL（自定义有效期）
     */
    public String getPresignedUrl(String storageKey, int duration, TimeUnit unit) throws Exception {
        try {
            return minioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .bucket(bucketName)
                            .object(storageKey)
                            .expiry(duration, unit)
                            .method(Method.GET)
                            .build()
            );
        } catch (MinioException | InvalidKeyException | IOException | NoSuchAlgorithmException e) {
            log.error("获取预签名URL失败, storageKey:{}", storageKey, e);
            throw new RuntimeException("获取文件访问链接失败", e);
        }
    }


    /**
     * 从 storageKey 中提取文件名
     *
     * @return 文件名（含扩展名）
     */
    public String getFileName(String storageKey) {
        if (storageKey == null || !storageKey.contains("/")) {
            return storageKey;
        }
        return storageKey.substring(storageKey.lastIndexOf("/") + 1);
    }

    /**
     * 获取文件流
     *
     * @param storageKey 存储键
     * @return 文件输入流（使用后需手动关闭）
     */
    public InputStream getFile(String storageKey) throws Exception {
        try {
            return minioClient.getObject(
                    GetObjectArgs.builder()
                            .bucket(bucketName)
                            .object(storageKey)
                            .build()
            );
        } catch (MinioException | InvalidKeyException | IOException | NoSuchAlgorithmException e) {
            log.error("获取文件失败, storageKey:{}", storageKey, e);
            throw new RuntimeException("获取文件失败", e);
        }
    }

    /**
     * 获取文件并返回 GetObjectResponse（可获取更多元信息）
     *
     * @param storageKey 存储键
     * @return GetObjectResponse（使用后需手动关闭）
     */
    public GetObjectResponse getFileResponse(String storageKey) throws Exception {
        try {
            return minioClient.getObject(
                    GetObjectArgs.builder()
                            .bucket(bucketName)
                            .object(storageKey)
                            .build()
            );
        } catch (MinioException | InvalidKeyException | IOException | NoSuchAlgorithmException e) {
            log.error("获取文件失败, storageKey:{}", storageKey, e);
            throw new RuntimeException("获取文件失败", e);
        }
    }

    /**
     * 删除单个文件
     */
    public void deleteFile(String storageKey) throws Exception {
        try {
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .bucket(bucketName)
                            .object(storageKey)
                            .build()
            );
        } catch (MinioException | InvalidKeyException | IOException | NoSuchAlgorithmException e) {
            log.error("删除文件失败, storageKey:{}", storageKey, e);
            throw new RuntimeException("删除文件失败", e);
        }
    }

    /**
     * 批量删除文件（删除某个前缀下的所有对象）
     * 常用于清理孤儿对象或废弃会话
     */
    public void deleteByPrefix(String prefix) throws Exception {
        Iterable<Result<Item>> objects = minioClient.listObjects(
                ListObjectsArgs.builder()
                        .bucket(bucketName)
                        .prefix(prefix)
                        .recursive(true)
                        .build()
        );
        for (Result<Item> result : objects) {
            try {
                Item item = result.get();
                minioClient.removeObject(
                        RemoveObjectArgs.builder()
                                .bucket(bucketName)
                                .object(item.objectName())
                                .build()
                );
            } catch (MinioException | InvalidKeyException | IOException | NoSuchAlgorithmException e) {
                log.error("批量删除对象失败, prefix:{}", prefix, e);
            }
        }
    }

    /**
     * 替换文件（先删除旧文件，再上传新文件到同一位置）
     *
     * @param file       新文件（MultipartFile）
     * @param storageKey 旧文件的 storageKey（同时作为新文件的目标位置）
     * @throws Exception 上传失败
     */
    public void replaceFile(MultipartFile file, String storageKey) throws Exception {
        deleteFile(storageKey);
        log.info("替换文件，旧文件已删除, storageKey={}", storageKey);
        try (InputStream inputStream = file.getInputStream()) {
            putObject(storageKey, inputStream, file.getSize(), file.getContentType());
        }
        log.info("替换文件完成, storageKey={}", storageKey);
    }

    /**
     * 替换文件（先删除旧文件，再上传新文件到同一位置）
     *
     * @param storageKey  文件存储键（同时用于删除旧文件和上传新文件）
     * @param inputStream 新文件流
     * @param fileSize    文件大小
     * @param contentType MIME类型
     * @throws Exception 上传失败
     */
    public void replaceFile(String storageKey, InputStream inputStream, long fileSize, String contentType) throws Exception {
        deleteFile(storageKey);
        log.info("替换文件，旧文件已删除, storageKey={}", storageKey);
        putObject(storageKey, inputStream, fileSize, contentType);
        log.info("替换文件完成, storageKey={}", storageKey);
    }

    /**
     * 判断文件是否存在
     *
     * @param storageKey 存储键
     * @return true 存在, false 不存在
     */
    public boolean fileExists(String storageKey) {
        try {
            minioClient.statObject(
                    StatObjectArgs.builder()
                            .bucket(bucketName)
                            .object(storageKey)
                            .build()
            );
            return true;
        } catch (MinioException e) {
            return false;
        } catch (InvalidKeyException | IOException | NoSuchAlgorithmException e) {
            log.error("判断文件是否存在失败, storageKey:{}", storageKey, e);
            return false;
        }
    }

    // ----------- 内部方法 -----------
    private void putObject(String storageKey, InputStream inputStream, long fileSize, String contentType) throws Exception {
        try {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(storageKey)
                            .stream(inputStream, fileSize, -1)
                            .contentType(contentType)
                            .build()
            );
        } catch (MinioException | InvalidKeyException | IOException | NoSuchAlgorithmException e) {
            log.error("MinIO上传失败, storageKey:{}", storageKey, e);
            throw new RuntimeException("文件上传失败", e);
        }
    }

    // ----------- 批量操作方法 -----------

    /**
     * 批量上传文件
     *
     * @param items 上传文件列表
     * @return 成功上传的数量
     */
    public int batchUploadFiles(List<UploadFileItem> items) throws Exception {
        if (ObjectUtil.isEmpty(items)) {
            return 0;
        }

        int successCount = 0;
        for (UploadFileItem item : items) {
            try {
                putObject(item.getStorageKey(), item.getInputStream(), item.getFileSize(), item.getContentType());
                successCount++;
                log.debug("批量上传成功, storageKey={}", item.getStorageKey());
            } catch (Exception e) {
                log.error("批量上传失败, storageKey={}", item.getStorageKey(), e);
                throw new RuntimeException("批量上传失败: " + item.getStorageKey(), e);
            }
        }

        log.info("批量上传完成, 成功{}/{}个文件", successCount, items.size());
        return successCount;
    }

    private void createBucketIfNotExists() {
        try {
            boolean found = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            if (!found) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
                log.info("已创建 MinIO 存储桶: {}", bucketName);
            }
        } catch (Exception e) {
            log.error("检查/创建存储桶失败", e);
        }
    }

    /**
     * 批量上传文件项
     */
    @Data
    @Builder
    @AllArgsConstructor
    public static class UploadFileItem {
        /**
         * 存储键
         */
        private String storageKey;

        /**
         * 文件输入流
         */
        private InputStream inputStream;

        /**
         * 文件大小
         */
        private long fileSize;

        /**
         * MIME 类型
         */
        private String contentType;
    }
}
