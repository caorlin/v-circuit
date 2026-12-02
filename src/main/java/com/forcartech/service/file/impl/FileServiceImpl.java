package com.forcartech.service.file.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.alibaba.excel.EasyExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.mapper.project.ProjectMapper;
import com.forcartech.mapper.vehicle.VehicleModelMapper;
import com.forcartech.model.dto.file.ExcelCellsUpdateRequest;
import com.forcartech.model.entity.*;
import com.forcartech.model.enums.FileParseStatusEnum;
import com.forcartech.model.enums.FileParseTaskStatusEnum;
import com.forcartech.model.enums.FileStatusEnum;
import com.forcartech.model.enums.FileTypeEnum;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.manager.MinioManager;
import com.forcartech.common.util.FileTypeUtil;
import com.forcartech.mapper.file.FileMetadataMapper;
import com.forcartech.mapper.file.FileTableExtractTaskMapper;
import com.forcartech.mapper.system.UserMapper;
import com.forcartech.model.dto.file.CircuitFileQueryRequest;
import com.forcartech.model.vo.file.CircuitFileVO;
import com.forcartech.model.vo.file.ExcelSheetDataVO;
import com.forcartech.model.vo.file.ExcelSheetVO;
import com.forcartech.model.vo.file.FileMetadataVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.file.FileService;
import com.forcartech.mapper.file.FileMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.FileCopyUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author zyj
 * @description 针对表【file(文件表)】的数据库操作Service实现
 * @createDate 2026-07-02 14:11:42
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileServiceImpl extends ServiceImpl<FileMapper, CircuitFile>
        implements FileService {
    private final MinioManager minioManager;
    private final FileMapper fileMapper;
    private final FileMetadataMapper fileMetadataMapper;
    private final FileTableExtractTaskMapper fileTableExtractTaskMapper;
    private final UserMapper userMapper;
    private final ProjectMapper projectMapper;
    private final VehicleModelMapper vehicleModelMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FileMetadataVO upload(MultipartFile file, Long projectId, Long vehicleModelId, LoginUserVO loginUser) {
        log.info("开始执行文件上传接口,username={},projectId={},vehicleModelId={}", loginUser.getUsername(), projectId, vehicleModelId);

        Project project = projectMapper.selectById(projectId);
        if (ObjectUtil.isNull(project)) {
            log.error("执行文件上传接口失败,不存在的项目,username={},projectId={},vehicleModelId={}", loginUser.getUsername(), projectId, vehicleModelId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "项目不存在");
        }

        VehicleModel vehicleModel = vehicleModelMapper.selectById(vehicleModelId);
        if (ObjectUtil.isNull(vehicleModel)) {
            log.error("执行文件上传接口失败,车型不存在,username={},projectId={},vehicleModelId={}", loginUser.getUsername(), projectId, vehicleModelId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "车型不存在");
        }

        CircuitFile insertCircuitFileData = new CircuitFile();

        try (InputStream inputStream = file.getInputStream()) {
            //获取文件 mimeType
            String mimeType = FileTypeUtil.detectMimeType(inputStream);
            //获取文件类型
            FileTypeEnum fileType = FileTypeUtil.getFileUploadType(mimeType);
            if (ObjectUtil.isNull(fileType)) {
                log.error("上传文件接口执行失败,暂不支持的文件类型,mimeType={}", mimeType);
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "暂不支持的文件类型");
            }

            log.info("执行文件上传接口,开始将文件数据插入到数据库,vehicleModelId={},username={},fileType={}", vehicleModelId, loginUser.getUsername(), fileType);

            //保存文件信息
            insertCircuitFileData = getInsertFileData(projectId, vehicleModelId, loginUser.getId(), fileType);
            String originalFilename = file.getOriginalFilename();
            insertCircuitFileData.setFileName(originalFilename.substring(0, originalFilename.indexOf(".")));
            boolean isSucceed = save(insertCircuitFileData);

            log.info("执行文件上传接口,成功将文件数据插入到数据库,vehicleModelId={},username={},fileId={}", vehicleModelId, loginUser.getUsername(), insertCircuitFileData.getId());

            //设置保存文件元数据的数据
            FileMetadata insertFileMetadataData = getInsertFileMetadataData(projectId, vehicleModelId, originalFilename, file.getSize(), mimeType);
            insertFileMetadataData.setFileId(insertCircuitFileData.getId());
            if (fileType.getType().equals(FileTypeEnum.ARCHIVE.getType())) {
                insertFileMetadataData.setIsArchive(1);
            }

            //文件保存成功后上传到minio对象存储
            if (isSucceed) {
                log.info("执行文件上传接口,开始将文件上传到对象存储服务器中,projectId={},vehicleModelId={},username={},fileType={}", projectId, vehicleModelId, loginUser.getUsername(), fileType);

                insertCircuitFileData.setStatus(FileStatusEnum.UPLOADING.getStatus());
                updateById(insertCircuitFileData);

                String storageKey = minioManager.uploadFile(file, projectId, vehicleModelId, loginUser.getId(), insertCircuitFileData.getId());

                log.info("执行文件上传接口,成功将文件上传到对象存储服务器,storageKey={}", storageKey);
                insertFileMetadataData.setStorageKey(storageKey);
            }

            log.info("执行文件上传接口,开始保存文件元数据到数据库,vehicleModelId={},username={},fileId={}", vehicleModelId, loginUser.getUsername(), insertCircuitFileData.getId());
            //保存元数据
            fileMetadataMapper.insert(insertFileMetadataData);

            insertCircuitFileData.setStatus(FileStatusEnum.UPLOADED.getStatus());
            updateById(insertCircuitFileData);

            log.info("执行文件上传接口,成功将保存文件元数据到数据库,projectId={},vehicleModelId={},username={},fileMetadataId={}", projectId, vehicleModelId, loginUser.getUsername(), insertFileMetadataData.getId());

            //保存任务状态
            FileTableExtractTask task = new FileTableExtractTask();
            task.setFileMetadataId(insertFileMetadataData.getId());
            task.setUserId(loginUser.getId());
            task.setStatus(FileParseTaskStatusEnum.PENDING.getStatus());
            task.setProjectId(projectId);
            task.setVehicleModelId(vehicleModelId);
            //目前固定解析为excel
            task.setParseType("excel");
            fileTableExtractTaskMapper.insert(task);

            //异步执行文件解析
            //fileTableExtractExecutor.executor(task, fileType);
            FileMetadataVO fileMetadataVO = new FileMetadataVO();
            BeanUtil.copyProperties(insertFileMetadataData, fileMetadataVO);
            return fileMetadataVO;
        } catch (Exception e) {
            log.error("执行文件上传接口失败,projectId={},vehicleModelId={},username={}", projectId, vehicleModelId, loginUser.getUsername(), e);
            if (ObjectUtil.isNotNull(insertCircuitFileData)) {
                insertCircuitFileData.setStatus(FileStatusEnum.FAILED.getStatus());
                updateById(insertCircuitFileData);
            }
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }

    }

    @Override
    public List<CircuitFileVO> getFileList(CircuitFileQueryRequest request) {
        log.info("开始执行获取文件列表接口");

        int pageNum = request.getPageNum();
        Integer pageSize = request.getPageSize();

        try {
            LambdaQueryWrapper<CircuitFile> wrapper = getQueryWrapper(request);

            // 查询文件信息
            Page<CircuitFile> page = new Page<>(pageNum, pageSize);
            Page<CircuitFile> filePage = fileMapper.selectPage(page, wrapper);
            List<CircuitFile> fileRecords = filePage.getRecords();

            // 获取文件上传用户id集合
            Set<Long> userIdList = fileRecords.stream().map(CircuitFile::getUserId).collect(Collectors.toSet());
            Set<Long> circuitFileIdList = fileRecords.stream().map(CircuitFile::getId).collect(Collectors.toSet());

            // 批量查询用户信息
            Map<Long, String> userIdUsernameMap = Map.of();
            if (CollUtil.isNotEmpty(userIdList)) {
                LambdaQueryWrapper<User> userLambdaQueryWrapper = new LambdaQueryWrapper<>();
                userLambdaQueryWrapper.in(User::getId, userIdList);
                List<User> userList = userMapper.selectList(userLambdaQueryWrapper);
                userIdUsernameMap = userList.stream()
                        .collect(Collectors.toMap(User::getId, User::getUsername));
            }


            //批量查询文件元数据信息
            Map<Long, FileMetadata> fileIdRefFileMetadataMap = Map.of();
            if (CollUtil.isNotEmpty(circuitFileIdList)) {
                LambdaQueryWrapper<FileMetadata> fileMetadataLambdaQueryWrapper = new LambdaQueryWrapper<>();
                fileMetadataLambdaQueryWrapper.in(FileMetadata::getFileId, circuitFileIdList)
                        .isNull(FileMetadata::getParentId)
                        .eq(FileMetadata::getProjectId, request.getProjectId())
                        .eq(request.getVehicleModelId() != null && request.getVehicleModelId() > 0, FileMetadata::getVehicleModelId, request.getVehicleModelId());
                List<FileMetadata> fileMetadataList = fileMetadataMapper.selectList(fileMetadataLambdaQueryWrapper);
                fileIdRefFileMetadataMap = fileMetadataList.stream()
                        .collect(Collectors.toMap(FileMetadata::getFileId, Function.identity()));
            }

            //组装结果
            Map<Long, String> finalUserIdUsernameMap = userIdUsernameMap;
            Map<Long, FileMetadata> finalFileIdRefFileMetadataMap = fileIdRefFileMetadataMap;
            List<CircuitFileVO> fileVOList = fileRecords.stream().map(file -> {
                CircuitFileVO vo = new CircuitFileVO();
                BeanUtil.copyProperties(file, vo);
                vo.setUsername(finalUserIdUsernameMap.getOrDefault(file.getUserId(), ""));
                FileMetadata fileMetadata = finalFileIdRefFileMetadataMap.get(file.getId());
                String originalName = fileMetadata.getOriginalName();
                String filename = originalName.substring(0, originalName.indexOf("."));
                vo.setFilename(filename);
                vo.setParseStatus(fileMetadata.getParseStatus());
                vo.setFileMetadataId(fileMetadata.getId());
                return vo;
            }).toList();

            log.info("执行获取文件列表成功,result={}", JSONUtil.toJsonStr(fileVOList));
            return fileVOList;
        } catch (Exception e) {
            log.error("执行获取文件列表失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "操作失败");
        }
    }

    /**
     * 构建插入到文件表数据
     *
     * @param vehicleModelId 车型id
     * @param userId         用户id
     * @param fileUploadType 上传类型
     * @return 文件对象
     */
    private CircuitFile getInsertFileData(Long projectId, Long vehicleModelId, Long userId, FileTypeEnum fileUploadType) {
        CircuitFile insertCircuitFileData = new CircuitFile();
        insertCircuitFileData.setStatus(FileStatusEnum.PENDING.getStatus());
        insertCircuitFileData.setUserId(userId);
        insertCircuitFileData.setProjectId(projectId);
        insertCircuitFileData.setVehicleModelId(vehicleModelId);
        insertCircuitFileData.setFileType(fileUploadType.getType());
        return insertCircuitFileData;
    }

    /**
     * 构建插入到文件元数据表数据
     *
     * @param originalName 文件原始名称
     * @param fileSize     文件大小
     * @param mimeType     文件mimeType
     * @return 文件元数据对象
     */
    private FileMetadata getInsertFileMetadataData(Long projectId, Long vehicleModelId, String originalName, Long fileSize, String mimeType) {
        FileMetadata insertFileMetaData = new FileMetadata();
        insertFileMetaData.setOriginalName(originalName);
        insertFileMetaData.setFileSize(fileSize);
        insertFileMetaData.setMimeType(mimeType);
        insertFileMetaData.setProjectId(projectId);
        insertFileMetaData.setVehicleModelId(vehicleModelId);
        return insertFileMetaData;
    }

    @Override
    public LambdaQueryWrapper<CircuitFile> getQueryWrapper(CircuitFileQueryRequest request) {
        String fileName = request.getFileName();
        String fileStatus = request.getFileStatus();
        String userName = request.getUserName();
        String parseStatus = request.getParseStatus();
        Long projectId = request.getProjectId();
        Long vehicleModelId = request.getVehicleModelId();
        String sortField = request.getSortField();
        String sortOrder = request.getSortOrder();

        QueryWrapper<CircuitFile> wrapper = new QueryWrapper<>();
        wrapper.lambda()
                .eq(CircuitFile::getProjectId, projectId)
                .eq(vehicleModelId != null && vehicleModelId > 0, CircuitFile::getVehicleModelId, vehicleModelId);

        // 用户名模糊查询
        if (StrUtil.isNotBlank(userName)) {
            LambdaQueryWrapper<User> userQueryWrapper = new LambdaQueryWrapper<>();
            userQueryWrapper.like(User::getUsername, userName);
            List<User> userList = userMapper.selectList(userQueryWrapper);
            Set<Long> userIdList = userList.stream().map(User::getId).collect(Collectors.toSet());
            if (CollUtil.isNotEmpty(userIdList)) {
                wrapper.lambda().in(CircuitFile::getUserId, userIdList);
            } else {
                wrapper.lambda().eq(CircuitFile::getId, -1);
                return wrapper.lambda();
            }
        }

        // 文件名称或解析状态过滤
        if (StrUtil.isNotBlank(fileName) || StrUtil.isNotBlank(parseStatus)) {
            LambdaQueryWrapper<FileMetadata> metadataQueryWrapper = new LambdaQueryWrapper<>();
            metadataQueryWrapper.eq(FileMetadata::getProjectId, projectId)
                    .eq(FileMetadata::getVehicleModelId, vehicleModelId);
            if (StrUtil.isNotBlank(fileName)) {
                metadataQueryWrapper.like(FileMetadata::getOriginalName, fileName);
            }
            if (StrUtil.isNotBlank(parseStatus)) {
                metadataQueryWrapper.eq(FileMetadata::getParseStatus, parseStatus);
            }
            List<FileMetadata> fileMetadataList = fileMetadataMapper.selectList(metadataQueryWrapper);
            Set<Long> fileIdList = fileMetadataList.stream().map(FileMetadata::getFileId).collect(Collectors.toSet());
            if (CollUtil.isNotEmpty(fileIdList)) {
                wrapper.lambda().in(CircuitFile::getId, fileIdList);
            } else {
                wrapper.lambda().eq(CircuitFile::getId, -1);
                return wrapper.lambda();
            }
        }

        // 文件状态过滤
        if (StrUtil.isNotBlank(fileStatus)) {
            wrapper.lambda().eq(CircuitFile::getStatus, fileStatus);
        }

        // 排序（默认按创建时间降序）
        if (StrUtil.isNotBlank(sortField)) {
            wrapper.orderBy(true, "ascend".equals(sortOrder), sortField);
        } else {
            wrapper.lambda().orderByDesc(CircuitFile::getCreateTime);
        }

        return wrapper.lambda();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteFile(Long id) {
        log.info("开始执行删除文件接口,id={}", id);
        CircuitFile circuitFile = getById(id);
        if (ObjectUtil.isNull(circuitFile)) {
            log.error("删除文件失败,文件不存在,id={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "文件不存在");
        }

        try {
            removeById(id);
            LambdaQueryWrapper<FileMetadata> metadataQueryWrapper = new LambdaQueryWrapper<>();
            metadataQueryWrapper.eq(FileMetadata::getFileId, id);
            fileMetadataMapper.delete(metadataQueryWrapper);

            log.info("删除文件成功,id={}", id);
            return true;
        } catch (Exception e) {
            log.error("删除文件失败,id={}", id, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "删除文件失败");
        }
    }

    @Override
    public List<FileMetadataVO> getArchiveFileById(Long id, String fileType) {
        log.info("开始执行获取文件详细信息接口,fileId={}", id);


        LambdaQueryWrapper<CircuitFile> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitFile::getId, id).eq(CircuitFile::getFileType, fileType);
        CircuitFile circuitFile = getOne(wrapper);
        if (ObjectUtil.isNull(circuitFile)) {
            log.error("获取文件详细信息接口执行失败,文件不存在,id={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        try {
            FileMetadata archiveMetadata = getArchiveMetadataById(circuitFile.getId());

            List<FileMetadata> fileMetadataList = getFileMetadataByFileId(circuitFile.getId());
            List<FileMetadataVO> result = fileMetadataList.stream()
                    .filter(fileMetadata -> fileMetadata.getParentId() != null)
                    .map(fileMetadata -> {
                        FileMetadataVO vo = new FileMetadataVO();
                        BeanUtil.copyProperties(fileMetadata, vo);
                        String originalName = fileMetadata.getOriginalName();
                        vo.setOriginalName(originalName.substring(0, originalName.indexOf(".")));
                        vo.setParseStatus(fileMetadata.getParseStatus());
                        vo.setSourceFile(archiveMetadata.getOriginalName());
                        return vo;
                    }).toList();
            log.info("执行获取文件详细信息接口成功,fileId={},fileSize={}", id, result.size());
            return result;
        } catch (Exception e) {
            log.error("执行获取文件详细信息接口失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }

    }

    @Override
    public void download(Long id, HttpServletResponse response) throws Exception {
        log.info("开始执行文件下载接口,fileMetadataId={}", id);

        FileMetadata fileMetadata = fileMetadataMapper.selectById(id);
        if (ObjectUtil.isNull(fileMetadata)) {
            log.error("文件下载接口,文件不存在,fileMetadataId={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "文件不存在");
        }
        if (!fileMetadata.getParseStatus().equals(FileParseStatusEnum.COMPLETED.getStatus())
                || StrUtil.isBlank(fileMetadata.getParseResultStorageKey())) {
            log.error("文件下载接口,文件未解析解析完成,fileMetadataId={}", id);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件解析失败或未解析完成");
        }
        InputStream inputStream = null;
        BufferedInputStream bufferedInputStream = null;
        BufferedOutputStream bufferedOutputStream = null;

        try {
            String fileName = minioManager.getFileName(fileMetadata.getParseResultStorageKey());

            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            response.setHeader("Content-Disposition", "attachment;filename=" + URLEncoder.encode(fileName, StandardCharsets.UTF_8));

            inputStream = minioManager.getFile(fileMetadata.getParseResultStorageKey());

            bufferedInputStream = new BufferedInputStream(inputStream);
            bufferedOutputStream = new BufferedOutputStream(response.getOutputStream());
            FileCopyUtils.copy(bufferedInputStream, bufferedOutputStream);
        } catch (Exception e) {
            log.error("文件下载接口,文件下载失败,fileMetadataId={}", id, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        } finally {
            if (null != inputStream) {
                inputStream.close();
            }
            if (null != bufferedInputStream) {
                bufferedInputStream.close();
            }
            if (null != bufferedOutputStream) {
                bufferedOutputStream.flush();
                bufferedOutputStream.close();
            }

        }
    }

    @Override
    public List<ExcelSheetVO> getExcelSheetList(Long fileMetadataId) {
        log.info("开始执行获取 Excel 文件 sheet 列表接口,fileMetadataId={}", fileMetadataId);

        FileMetadata fileMetadata = fileMetadataMapper.selectById(fileMetadataId);
        if (ObjectUtil.isNull(fileMetadata)) {
            log.error("获取 Excel 文件 sheet 列表接口文件元数据不存在,fileMetadataId={}", fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        if (!StrUtil.equals(fileMetadata.getParseStatus(), FileParseStatusEnum.COMPLETED.getStatus())) {
            log.error("获取 Excel 文件 sheet 列表接口文件尚解析完成,status={},fileMetadataId={}", fileMetadata.getParseStatus(), fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        String parseResultStorageKey = fileMetadata.getParseResultStorageKey();
        if (StrUtil.isBlank(parseResultStorageKey)) {
            log.error("获取 Excel 文件 sheet 列表接口 parseResultStorageKey 不存在,fileMetadataId={}", fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        if (!minioManager.fileExists(fileMetadata.getParseResultStorageKey())) {
            log.error("获取 Excel 文件 sheet 列表接口,文件不存在,fileMetadataId={},parseResultStorageKey={}", fileMetadataId, parseResultStorageKey);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        Workbook workbook = null;
        try (InputStream inputStream = minioManager.getFile(parseResultStorageKey)) {
            workbook = WorkbookFactory.create(inputStream);
            List<ExcelSheetVO> result = new ArrayList<>();

            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                Sheet sheet = workbook.getSheetAt(i);
                ExcelSheetVO excelSheetVO = new ExcelSheetVO();
                excelSheetVO.setSheetName(sheet.getSheetName());
                excelSheetVO.setRowCount(sheet.getLastRowNum() + 1);
                int maxColumnCount = getMaxColumnCount(sheet);
                excelSheetVO.setColCount(maxColumnCount);
                result.add(excelSheetVO);
            }

            log.info("获取 Excel 文件 sheet 列表接口执行成功,sheetSize={},fileMetadataId={}", result.size(), fileMetadataId);
            return result;
        } catch (Exception e) {
            log.error("获取 Excel 文件 sheet 列表接口执行成功,fileMetadataId={}", fileMetadataId, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        } finally {
            if (ObjectUtil.isNotNull(workbook)) {
                try {
                    workbook.close();
                } catch (IOException e) {
                    throw new BusinessException(ErrorCode.SYSTEM_ERROR);
                }
            }
        }

    }

    @Override
    public ExcelSheetDataVO getExcelSheetData(Long fileMetadataId, String sheetName, Integer pageNum, Integer pageSize) {
        log.info("开始执行获取 Excel  文件 sheet 详情数据接口,fileMetadataId={}，sheetName={}", fileMetadataId, sheetName);

        FileMetadata fileMetadata = fileMetadataMapper.selectById(fileMetadataId);
        if (ObjectUtil.isNull(fileMetadata)) {
            log.error("获取 Excel  文件 sheet 详情数据接口,fileMetadataId={}", fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        if (!StrUtil.equals(fileMetadata.getParseStatus(), FileParseStatusEnum.COMPLETED.getStatus())) {
            log.error("获取 Excel  文件 sheet 详情数据接口文件尚解析完成,status={},fileMetadataId={}", fileMetadata.getParseStatus(), fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        String parseResultStorageKey = fileMetadata.getParseResultStorageKey();
        if (StrUtil.isBlank(parseResultStorageKey)) {
            log.error("获取 Excel  文件 sheet 详情数据接口 parseResultStorageKey 不存在,fileMetadataId={}", fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        if (!minioManager.fileExists(fileMetadata.getParseResultStorageKey())) {
            log.error("获取 Excel  文件 sheet 详情数据接口,文件不存在,fileMetadataId={},parseResultStorageKey={}", fileMetadataId, parseResultStorageKey);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        try (InputStream inputStream = minioManager.getFile(parseResultStorageKey)) {
            // 读取指定 sheet 全部数据(EasyExcel 流式读取)
            List<Map<Integer, String>> allRows = EasyExcel.read(inputStream)
                    .sheet(sheetName)
                    .doReadSync();

            if (CollUtil.isEmpty(allRows)) {
                return new ExcelSheetDataVO();
            }

            //读取首行
            Map<Integer, String> headerRow = allRows.get(0);
            List<String> headerList = headerRow.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .map(Map.Entry::getValue)
                    .toList();

            // 剩余行为数据
            List<List<String>> allDataList = allRows.stream()
                    .skip(1)
                    .map(row -> row.entrySet().stream()
                            .sorted(Map.Entry.comparingByKey())
                            .map(Map.Entry::getValue)
                            .toList())
                    .toList();

            // 分页截取
            int totalRows = allDataList.size();
            int start = (pageNum - 1) * pageSize;
            int end = Math.min(start + pageSize, totalRows);
            List<List<String>> pageRows = start < totalRows ? allDataList.subList(start, end) : List.of();

            ExcelSheetDataVO vo = new ExcelSheetDataVO();
            vo.setSheetName(sheetName);
            vo.setHeaders(headerList);
            vo.setRows(pageRows);
            vo.setTotalRows((long) totalRows);
            vo.setPageNumber(pageNum);
            vo.setPageSize(pageSize);

            log.info("获取 Excel 文件 sheet 详情数据成功,sheetName={},totalRows={},pageRows={}", sheetName, totalRows, pageRows.size());
            return vo;
        } catch (Exception e) {
            log.error("获取 Excel 文件 sheet 详情数据失败,fileMetadataId={},sheetName={}", fileMetadataId, sheetName, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }
    }

    @Override
    public ResponseEntity<Void> updateExcelCells(Long fileMetadataId, String sheetName, List<ExcelCellsUpdateRequest> requests) {
        log.info("开始执行 Excel 内容修改接口,fileMetadataId={},sheetName={},request={}", fileMetadataId, sheetName, JSONUtil.toJsonStr(requests));

        FileMetadata fileMetadata = fileMetadataMapper.selectById(fileMetadataId);
        if (ObjectUtil.isNull(fileMetadata)) {
            log.error("执行 Excel 内容修改接口,fileMetadataId={}", fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        if (!StrUtil.equals(fileMetadata.getParseStatus(), FileParseStatusEnum.COMPLETED.getStatus())) {
            log.error("执行 Excel 内容修改接口,status={},fileMetadataId={}", fileMetadata.getParseStatus(), fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        String parseResultStorageKey = fileMetadata.getParseResultStorageKey();
        if (StrUtil.isBlank(parseResultStorageKey)) {
            log.error("执行 Excel 内容修改接口 parseResultStorageKey 不存在,fileMetadataId={}", fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        if (!minioManager.fileExists(fileMetadata.getParseResultStorageKey())) {
            log.error("执行 Excel 内容修改接口,文件不存在,fileMetadataId={},parseResultStorageKey={}", fileMetadataId, parseResultStorageKey);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        try (InputStream inputStream = minioManager.getFile(parseResultStorageKey)) {
            Workbook workbook = WorkbookFactory.create(inputStream);

            Sheet sheet = workbook.getSheet(sheetName);

            if (ObjectUtil.isNull(sheet)) {
                return ResponseEntity.notFound().build();
            }

            for (ExcelCellsUpdateRequest request : requests) {
                Row row = sheet.getRow(request.getRow());
                if (ObjectUtil.isNull(row)) {
                    row = sheet.createRow(request.getRow());
                }

                Cell cell = row.getCell(request.getCol());
                if (ObjectUtil.isNull(cell)) {
                    cell = row.createCell(request.getCol());
                }

                setCellValue(cell, request.getValue());
            }

            //替换文件
            File tempFile = FileUtil.file(FileUtil.getTmpDirPath(), "/excel/update/", IdUtil.fastSimpleUUID() + ".xlsx");
            try (BufferedOutputStream os = FileUtil.getOutputStream(tempFile)) {
                workbook.write(os);
            } finally {
                workbook.close();
            }

            try (BufferedInputStream tempFileSteam = FileUtil.getInputStream(tempFile)) {
                String mimeType = FileTypeUtil.guessMimeTypeFromName(FileUtil.getName(tempFile));
                int fileLength = FileUtil.readBytes(tempFile).length;
                minioManager.replaceFile(parseResultStorageKey, tempFileSteam, fileLength, mimeType);
            } finally {
                FileUtil.del(tempFile);
            }

            log.info("执行 Excel 内容修改接口,执行成功,fileMetadataId={},parseResultStorageKey={}", fileMetadataId, parseResultStorageKey);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.info("执行 Excel 内容修改接口,执行失败,fileMetadataId={},parseResultStorageKey={}", fileMetadataId, parseResultStorageKey, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }
    }

    /**
     * 删除文件关联的子元数据和解析任务
     *
     * @param metadataId 文件元数据id
     */
    private void deleteFileAssociateData(Long metadataId) {
        //删除子元数据（解压产生的文件元数据）
        LambdaQueryWrapper<FileMetadata> metadataWrapper = new LambdaQueryWrapper<>();
        metadataWrapper.eq(FileMetadata::getParentId, metadataId);
        fileMetadataMapper.delete(metadataWrapper);

        //删除关联的解析任务
        LambdaQueryWrapper<FileTableExtractTask> taskWrapper = new LambdaQueryWrapper<>();
        taskWrapper.eq(FileTableExtractTask::getFileMetadataId, metadataId);
        fileTableExtractTaskMapper.delete(taskWrapper);
    }

    private FileMetadata getArchiveMetadataById(Long id) {
        LambdaQueryWrapper<FileMetadata> fileMetadataLambdaQueryWrapper = new LambdaQueryWrapper<>();
        fileMetadataLambdaQueryWrapper.eq(FileMetadata::getFileId, id)
                .isNull(FileMetadata::getParentId);
        return fileMetadataMapper.selectOne(fileMetadataLambdaQueryWrapper);
    }


    private List<FileMetadata> getFileMetadataByFileId(Long id) {
        LambdaQueryWrapper<FileMetadata> fileMetadataLambdaQueryWrapper = new LambdaQueryWrapper<>();
        fileMetadataLambdaQueryWrapper.eq(FileMetadata::getFileId, id);
        return fileMetadataMapper.selectList(fileMetadataLambdaQueryWrapper);
    }

    private String replaceRelativePath(FileMetadata fileMetadata, MultipartFile file) {
        if (ObjectUtil.isNull(fileMetadata) || file.isEmpty()) {
            return "";
        }
        String relativePath = fileMetadata.getRelativePath();
        String originalFilename = file.getOriginalFilename();
        return relativePath.replace(
                relativePath.substring(relativePath.lastIndexOf("/") + 1),
                Optional.ofNullable(originalFilename).orElse("")
        );
    }

    /**
     * 获取 Sheet 最大列数
     */
    private int getMaxColumnCount(Sheet sheet) {
        int maxCols = 0;
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row != null) {
                maxCols = Math.max(maxCols, row.getLastCellNum());
            }
        }
        return maxCols;
    }

    private void setCellValue(Cell cell, Object value) {
        cell.setBlank();
        switch (value) {
            case null -> cell.setBlank();
            case Number number -> cell.setCellValue(number.doubleValue());
            case Boolean b -> cell.setCellValue(b);
            default -> cell.setCellValue(String.valueOf(value));
        }
    }
}




