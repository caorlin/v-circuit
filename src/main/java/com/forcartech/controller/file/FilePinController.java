package com.forcartech.controller.file;

import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ExcelUtil;
import com.forcartech.common.util.PinNodeExcel;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.model.dto.file.FilePinQueryRequest;
import com.forcartech.model.vo.file.FilePinRowVO;
import com.forcartech.model.vo.file.FilePinSaveResultVO;
import com.forcartech.service.file.FilePinQueryService;
import com.forcartech.service.file.FilePinSaveService;
import com.forcartech.service.system.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/file")
@Tag(name = "原理图针脚")
public class FilePinController {

    private final FilePinQueryService filePinQueryService;
    private final FilePinSaveService filePinSaveService;
    private final UserService userService;

    @PostMapping("/pins/node-codes")
    @Operation(summary = "导入 Excel 中的原理图图纸编号")
    public BaseResponse<List<String>> importNodeCodes(@RequestPart("file") MultipartFile file) {
        userService.getLoginUser();
        if (file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请选择图纸编号名单 Excel");
        }
        try (var input = file.getInputStream()) {
            return ResultUtils.success(PinNodeExcel.read(input));
        } catch (BusinessException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "无法读取图纸编号名单，请上传有效的 XLS 或 XLSX 文件");
        }
    }

    @GetMapping("/pins/node-codes/template")
    @Operation(summary = "下载原理图图纸编号导入模板")
    public void downloadNodeCodesTemplate(HttpServletResponse response) throws IOException {
        userService.getLoginUser();
        var template = new ByteArrayOutputStream();
        PinNodeExcel.writeTemplate(template);
        ExcelUtil.setAttachmentHeader(response, "图纸编号导入模板.xlsx");
        template.writeTo(response.getOutputStream());
    }

    @PostMapping("/{fileMetadataId}/pins/query")
    @Operation(summary = "按图纸编号批量查询 PDF 原理图针脚")
    public BaseResponse<List<FilePinRowVO>> query(@PathVariable Long fileMetadataId,
                                                  @RequestBody FilePinQueryRequest request) {
        return ResultUtils.success(queryRows(fileMetadataId, request));
    }

    @PostMapping("/{fileMetadataId}/pins/export")
    @Operation(summary = "将 PDF 原理图针脚明细导出为 Excel")
    public void export(@PathVariable Long fileMetadataId,
                       @RequestBody FilePinQueryRequest request,
                       HttpServletResponse response) {
        // 在写入附件响应头前完成查询，使权限或解析错误仍能以 JSON 返回。
        List<FilePinRowVO> rows = queryRows(fileMetadataId, request);
        ExcelUtil.exportToResponse(response, "针脚明细.xlsx", FilePinRowVO.class, "针脚明细", rows);
    }

    @PostMapping("/{fileMetadataId}/pins/save")
    @Operation(summary = "保存 PDF 节点针脚定义", description = "按编号重新解析来源 PDF，事务内覆盖该文件本次节点的结果，保留跨页及冲突记录")
    public BaseResponse<FilePinSaveResultVO> save(@PathVariable Long fileMetadataId,
                                                 @RequestBody FilePinQueryRequest request) {
        return ResultUtils.success(filePinSaveService.save(fileMetadataId, request.nodeCodes(),
                userService.getLoginUser()));
    }

    private List<FilePinRowVO> queryRows(Long fileMetadataId, FilePinQueryRequest request) {
        return filePinQueryService.query(fileMetadataId, request.nodeCodes(), userService.getLoginUser())
                .stream()
                .map(FilePinRowVO::from)
                .toList();
    }
}
