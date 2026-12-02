package com.forcartech.controller.file;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.forcartech.common.annotation.OperationLog;
import com.forcartech.model.dto.file.ExcelCellsUpdateRequest;
import com.forcartech.model.enums.FileTypeEnum;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.model.dto.file.CircuitFileQueryRequest;
import com.forcartech.model.vo.file.CircuitFileVO;
import com.forcartech.model.vo.file.ExcelSheetDataVO;
import com.forcartech.model.vo.file.ExcelSheetVO;
import com.forcartech.model.vo.file.FileMetadataVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.file.FileService;
import com.forcartech.service.system.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * @author zyj
 * @date 2026/7/2 14:01
 * @description
 **/
@RestController
@RequestMapping("/file")
@RequiredArgsConstructor
@Tag(name = "FileController", description = "文件控制接口")
public class FileController {
    private final FileService fileService;
    private final UserService userService;

    @PostMapping("/upload/{projectId}/{vehicleModelId}")
    @Operation(summary = "文件上传接口", description = "支持单文件或压缩包上传")
    @Parameters({
            @Parameter(name = "file", description = "上传的文件", required = true, in = ParameterIn.DEFAULT),
            @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "vehicleModelId", description = "车型id", required = true, in = ParameterIn.PATH)
    })
    @OperationLog
    public BaseResponse<FileMetadataVO> upload(@RequestPart MultipartFile file,
                                     @PathVariable Long projectId,
                                     @PathVariable Long vehicleModelId) {
        LoginUserVO loginUser = userService.getLoginUser();

        ThrowUtils.throwIf(ObjectUtil.isNull(vehicleModelId), ErrorCode.PARAMS_ERROR, "请选择车型");
        ThrowUtils.throwIf(ObjectUtil.isNull(projectId), ErrorCode.PARAMS_ERROR, "请选择项目");
        ThrowUtils.throwIf(file.isEmpty(), ErrorCode.PARAMS_ERROR, "请选择需要上传的文件");
        ThrowUtils.throwIf(ObjectUtil.isNull(loginUser), ErrorCode.NOT_LOGIN_ERROR);

        return ResultUtils.success(fileService.upload(file, projectId, vehicleModelId, loginUser));
    }

    @PostMapping("/list")
    @OperationLog
    @Operation(summary = "获取文件列表")
    public BaseResponse<List<CircuitFileVO>> getFileList(@RequestBody CircuitFileQueryRequest request) {
        Long projectId = request.getProjectId();
        ThrowUtils.throwIf(ObjectUtil.isNull(projectId), ErrorCode.PARAMS_ERROR, "请选择项目");
        return ResultUtils.success(fileService.getFileList(request));
    }

    @DeleteMapping("/delete")
    @OperationLog
    @Operation(summary = "删除文件接口")
    public BaseResponse<Boolean> deleteFile(@RequestBody DeleteRequest request) {
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "文件id不能为空");

        return ResultUtils.success(fileService.deleteFile(id));
    }

    @GetMapping("/arhive/get/{id}/{fileType}")
    @OperationLog
    @Operation(summary = "获取压缩包解压文件详情接口")
    @Parameters({
            @Parameter(name = "id", description = "文件id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "fileType", description = "文件类型", required = true, in = ParameterIn.PATH)
    })
    public BaseResponse<List<FileMetadataVO>> getArchiveFileById(@PathVariable Long id, @PathVariable String fileType) {
        FileTypeEnum byType = FileTypeEnum.getByType(fileType.toLowerCase());
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "文件id不能为空");
        ThrowUtils.throwIf(ObjectUtil.isNull(byType), ErrorCode.PARAMS_ERROR, "未知的文件类型");
        ThrowUtils.throwIf(!byType.equals(FileTypeEnum.ARCHIVE), ErrorCode.PARAMS_ERROR, "文件类型错误");

        return ResultUtils.success(fileService.getArchiveFileById(id, fileType));
    }

    @GetMapping("/download/{id}")
    @OperationLog
    @Operation(summary = "文件下载接口", description = "目前只支持下载解析后的 EXCEL 文件")
    @Parameter(name = "id", description = "文件id", required = true, in = ParameterIn.PATH)
    public void download(@PathVariable Long id, HttpServletResponse response) throws Exception {
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "文件id不能为空");
        fileService.download(id, response);
    }

    @GetMapping("/excel/sheet/list/{fileMetadataId}")
    @Operation(summary = "获取 Excel 文件 sheet 列表")
    @Parameter(name = "fileMetaDataId", description = "文件元数据id", required = true, in = ParameterIn.PATH)
    public BaseResponse<List<ExcelSheetVO>> getExcelSheetList(@PathVariable Long fileMetadataId) {
        ThrowUtils.throwIf(fileMetadataId == null || fileMetadataId <= 0, ErrorCode.PARAMS_ERROR, "文件id不能为空");
        return ResultUtils.success(fileService.getExcelSheetList(fileMetadataId));
    }

    @GetMapping("/excel/get/data/{fileMetadataId}/{sheetName}")
    @Operation(summary = "获取指定文件的指定 Sheet 名称的数据")
    @Parameters({
            @Parameter(name = "fileMetadataId", description = "文件元数据id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "sheetName", description = "sheetName", required = true, in = ParameterIn.PATH),
            @Parameter(name = "pageNum", description = "页号", required = true, in = ParameterIn.QUERY),
            @Parameter(name = "pageSize", description = "每页数据量", required = true, in = ParameterIn.QUERY),
    })
    public BaseResponse<ExcelSheetDataVO> getExcelSheetData(@PathVariable Long fileMetadataId,
                                                            @PathVariable String sheetName,
                                                            @RequestParam Integer pageNum,
                                                            @RequestParam Integer pageSize) {
        ThrowUtils.throwIf(fileMetadataId == null || fileMetadataId <= 0, ErrorCode.PARAMS_ERROR, "文件id不能为空");
        ThrowUtils.throwIf(StrUtil.isBlank(sheetName), ErrorCode.PARAMS_ERROR, "sheetName 不能为空");
        if (ObjectUtil.isNull(pageNum)) {
            pageNum = 1;
        }
        if (ObjectUtil.isNull(pageSize)) {
            pageSize = 500;
        }

        return ResultUtils.success(fileService.getExcelSheetData(fileMetadataId, sheetName, pageNum, pageSize));
    }

    @PutMapping("/excel/update/cells/{fileMetadataId}/{sheetName}")
    @Operation(summary = "修改 Excel 文件内容")
    @Parameters({
            @Parameter(name = "fileMetadataId", description = "文件元数据id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "sheetName", description = "sheetName", required = true, in = ParameterIn.PATH)
    })
    public BaseResponse<ResponseEntity<Void>> updateExcelCells(@PathVariable Long fileMetadataId,
                                                               @PathVariable String sheetName,
                                                               @RequestBody List<ExcelCellsUpdateRequest> requests) {
        ThrowUtils.throwIf(fileMetadataId == null || fileMetadataId <= 0, ErrorCode.PARAMS_ERROR, "文件id不能为空");
        ThrowUtils.throwIf(StrUtil.isBlank(sheetName), ErrorCode.PARAMS_ERROR, "sheetName 不能为空");
        if (CollUtil.isEmpty(requests)) {
            return ResultUtils.success(ResponseEntity.ok().build());
        }
        return ResultUtils.success(fileService.updateExcelCells(fileMetadataId, sheetName, requests));
    }
}
