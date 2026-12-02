package com.forcartech.service.file;

import com.forcartech.model.entity.FileMetadata;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * @author damin
 * @description 针对表【file_metadata(文件元数据表)】的数据库操作Service
 * @createDate 2026-07-03 09:57:06
 */
public interface FileMetadataService extends IService<FileMetadata> {

    /**
     * 根据文件id获取压缩包元数据信息
     *
     * @param fileId 文件id
     * @return 压缩包元数据信息
     */
    FileMetadata getArchiveMetaData(Long fileId);
}
