package com.forcartech.mapper.file;

import com.forcartech.model.entity.FileMetadata;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
* @author damin
* @description 针对表【cirucit_file_metadata(文件元数据表)】的数据库操作Mapper
* @createDate 2026-07-16 15:44:59
* @Entity com.forcartech.model.entity.FileMetadata
*/
public interface FileMetadataMapper extends BaseMapper<FileMetadata> {

    /** 在保存事务中锁定来源文件，使同一 PDF 的覆盖写入按顺序完成。 */
    @Select("SELECT * FROM cirucit_file_metadata WHERE id = #{id} AND is_delete = 0 FOR UPDATE")
    FileMetadata selectForUpdate(@Param("id") Long id);
}




