package com.forcartech.service.file;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forcartech.model.dto.file.CircuitFileQueryRequest;
import com.forcartech.model.dto.file.ExcelCellsUpdateRequest;
import com.forcartech.model.entity.CircuitFile;
import com.forcartech.model.entity.FileMetadata;
import com.forcartech.model.vo.file.CircuitFileVO;
import com.forcartech.model.vo.file.ExcelSheetDataVO;
import com.forcartech.model.vo.file.ExcelSheetVO;
import com.forcartech.model.vo.file.FileMetadataVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.baomidou.mybatisplus.extension.service.IService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * @author zyj
 * @description 针对表【file(文件表)】的数据库操作Service
 * @createDate 2026-07-02 14:11:42
 */
public interface FileService extends IService<CircuitFile> {

    /**
     * 文件上传
     *
     * @param file           文件
     * @param projectId 项目id
     * @param vehicleModelId 车型id
     * @param loginUser      文件上传人
     * @return 文件元信息
     */
    FileMetadataVO upload(MultipartFile file, Long projectId, Long vehicleModelId, LoginUserVO loginUser);

    /**
     * 获取文件列表
     *
     * @param request 查询请求参数
     * @return 文件列表
     */
    List<CircuitFileVO> getFileList(CircuitFileQueryRequest request);

    /**
     * 获取查询条件
     *
     * @param request 请求参数
     * @return
     */
    LambdaQueryWrapper<CircuitFile> getQueryWrapper(CircuitFileQueryRequest request);

    /**
     * 删除文件
     *
     * @param id 文件id
     */
    Boolean deleteFile(Long id);

    /**
     * 获取压缩包解压文件详情
     *
     * @param id       文件id
     * @param fileType 文件类型
     * @return 文件详细信息
     */
    List<FileMetadataVO> getArchiveFileById(Long id, String fileType);

    /**
     * 文件下载,暂时只支持下载解析后的文件
     *
     * @param id       文件id
     * @param response
     * @return
     */
    void download(Long id, HttpServletResponse response) throws Exception;

    /**
     * 获取 Excel 文件 sheet 列表
     *
     * @param fileMetadataId 文件元数据id
     * @return Excel 文件 sheet 列表
     */
    List<ExcelSheetVO> getExcelSheetList(Long fileMetadataId);

    /**
     * 获取指定文件的指定 Sheet 名称的数据
     *
     * @param fileMetadataId 文件元数据id
     * @param sheetName      sheetName
     * @param pageNum        页号
     * @param pageSize       每页数据量
     * @return sheet数据
     */
    ExcelSheetDataVO getExcelSheetData(Long fileMetadataId, String sheetName, Integer pageNum, Integer pageSize);

    /**
     * 修改 Excel 文件内容
     *
     * @param fileMetadataId 文件元数据id
     * @param sheetName      sheetName
     * @param requests       修改参数
     * @return
     */
    ResponseEntity<Void> updateExcelCells(Long fileMetadataId, String sheetName, List<ExcelCellsUpdateRequest> requests);
}