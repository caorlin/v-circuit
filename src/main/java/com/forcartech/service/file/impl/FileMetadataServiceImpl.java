package com.forcartech.service.file.impl;

import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.mapper.file.FileMetadataMapper;
import com.forcartech.model.entity.FileMetadata;
import com.forcartech.service.file.FileMetadataService;
import org.springframework.stereotype.Service;

/**
 * @author zyj
 */
@Service
public class FileMetadataServiceImpl extends ServiceImpl<FileMetadataMapper, FileMetadata>
        implements FileMetadataService {

    @Override
    public FileMetadata getArchiveMetaData(Long fileId) {
        if (ObjectUtil.isNull(fileId)) {
            return null;
        }
        LambdaQueryWrapper<FileMetadata> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FileMetadata::getFileId, fileId)
                .eq(FileMetadata::getIsArchive, 1);

        return getOne(wrapper);
    }
}