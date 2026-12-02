package com.forcartech.controller.project;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.hutool.core.util.StrUtil;
import com.forcartech.common.constant.RoleConstant;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.model.dto.project.StandardFuseColorSaveRequest;
import com.forcartech.model.dto.project.StandardShapeStyleSaveRequest;
import com.forcartech.model.dto.project.StandardSymbolGenerateRequest;
import com.forcartech.model.dto.project.StandardSymbolGeometrySaveRequest;
import com.forcartech.model.vo.project.StandardVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.project.StandardService;
import com.forcartech.service.system.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author zyj
 * @date 2026/9/20 16:03
 * @description
 */
@RestController
@RequestMapping("/standard")
@Tag(name = "StandardController", description = "标准管理")
@RequiredArgsConstructor
public class StandardController {
    private final StandardService standardService;
    private final UserService userService;

    @GetMapping("/detail/{projectId}")
    @Operation(summary = "根据项目ID获取标准详情")
    @Parameter(name = "projectId", description = "项目ID", required = true, in = ParameterIn.PATH)
    public BaseResponse<StandardVO> getStandardDetail(@PathVariable Long projectId) {
        ThrowUtils.throwIf(projectId == null || projectId <= 0, ErrorCode.PARAMS_ERROR, "项目ID不能为空");
        return ResultUtils.success(standardService.getStandardDetail(projectId));
    }

    @PostMapping("/generate/{projectId}")
    @Operation(summary = "生成标准符号")
    @Parameter(name = "projectId", description = "项目ID", required = true, in = ParameterIn.PATH)
    @Parameter(name = "request", description = "生成标准符号请求参数", required = true, in = ParameterIn.QUERY)
    @Parameter(name = "file", description = "上传文件", required = true, in = ParameterIn.QUERY)
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<String> generateStandard(@PathVariable Long projectId, @RequestPart StandardSymbolGenerateRequest request, @RequestPart MultipartFile file) {
        ThrowUtils.throwIf(projectId == null || projectId <= 0, ErrorCode.PARAMS_ERROR, "项目ID不能为空");
        ThrowUtils.throwIf(StrUtil.isBlank(request.getSymbolKey()), ErrorCode.PARAMS_ERROR, "符号键不能为空");
        ThrowUtils.throwIf(file == null || file.isEmpty(), ErrorCode.PARAMS_ERROR, "请上传文件");
        return ResultUtils.success(standardService.generateStandard(projectId, request, file));
    }

    @PostMapping("/reset/all/{projectId}")
    @Operation(summary = "重置标准符号")
    @Parameter(name = "projectId", description = "项目ID", required = true, in = ParameterIn.PATH)
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Boolean> resetAllStandard(@PathVariable Long projectId) {
        ThrowUtils.throwIf(projectId == null || projectId <= 0, ErrorCode.PARAMS_ERROR, "项目ID不能为空");
        return ResultUtils.success(standardService.resetAllStandard(projectId));
    }

    @PostMapping("/reset/{projectId}/{symbolKey}")
    @Operation(summary = "重置标准符号")
    @Parameter(name = "projectId", description = "项目ID", required = true, in = ParameterIn.PATH)
    @Parameter(name = "symbolKey", description = "符号键", required = true, in = ParameterIn.PATH)
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Boolean> resetStandard(@PathVariable Long projectId, @PathVariable String symbolKey) {
        ThrowUtils.throwIf(projectId == null || projectId <= 0, ErrorCode.PARAMS_ERROR, "项目ID不能为空");
        ThrowUtils.throwIf(StrUtil.isBlank(symbolKey), ErrorCode.PARAMS_ERROR, "符号键不能为空");
        return ResultUtils.success(standardService.resetStandard(projectId, symbolKey));
    }

    @PostMapping("/save/shape/style/{projectId}")
    @Operation(summary = "保存标准符号样式")
    @Parameter(name = "projectId", description = "项目ID", required = true, in = ParameterIn.PATH)
    @Parameter(name = "symbolKey", description = "符号键", required = true, in = ParameterIn.PATH)
    @Parameter(name = "request", description = "保存标准符号样式请求参数", required = true, in = ParameterIn.QUERY)
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Boolean> saveShapeStyle(@PathVariable Long projectId, @RequestBody StandardShapeStyleSaveRequest request) {
        ThrowUtils.throwIf(projectId == null || projectId <= 0, ErrorCode.PARAMS_ERROR, "项目ID不能为空");
        ThrowUtils.throwIf(request == null, ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        return ResultUtils.success(standardService.saveShapeStyle(projectId, request));
    }

    @PostMapping("/save/fuse/color/{projectId}")
    @Operation(summary = "保存标准符号融合颜色")
    @Parameter(name = "projectId", description = "项目ID", required = true, in = ParameterIn.PATH)
    @Parameter(name = "request", description = "保存标准符号融合颜色请求参数", required = true, in = ParameterIn.QUERY)
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Boolean> saveFuseColor(@PathVariable Long projectId, @RequestBody StandardFuseColorSaveRequest request) {
        ThrowUtils.throwIf(projectId == null || projectId <= 0, ErrorCode.PARAMS_ERROR, "项目ID不能为空");
        ThrowUtils.throwIf(request == null, ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        return ResultUtils.success(standardService.saveFuseColor(projectId, request));
    }

    @PostMapping("/save/symbol/{projectId}")
    @Operation(summary = "保存符号几何接口")
    @Parameter(name = "projectId", description = "项目ID", required = true, in = ParameterIn.PATH)
    @Parameter(name = "request", description = "保存符号几何请求参数", required = true, in = ParameterIn.QUERY)
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Boolean> saveSymbolGeometry(@PathVariable Long projectId,
                                                    @RequestBody StandardSymbolGeometrySaveRequest request) {
        ThrowUtils.throwIf(projectId == null || projectId <= 0, ErrorCode.PARAMS_ERROR, "项目ID不能为空");
        ThrowUtils.throwIf(request == null, ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        ThrowUtils.throwIf(StrUtil.isBlank(request.getSymbolKey()), ErrorCode.PARAMS_ERROR, "符号键不能为空");
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(standardService.saveSymbolGeometry(projectId, request, loginUser));
    }

    @PostMapping("/reset/fuse/style/{projectId}/{fuseKey}")
    @Operation(summary = "重置标准符号保险丝样式")
    @Parameter(name = "projectId", description = "项目ID", required = true, in = ParameterIn.PATH)
    @Parameter(name = "fuseKey", description = "融合键", required = true, in = ParameterIn.PATH)
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Boolean> resetFuseStyle(@PathVariable Long projectId, @PathVariable String fuseKey) {
        ThrowUtils.throwIf(projectId == null || projectId <= 0, ErrorCode.PARAMS_ERROR, "项目ID不能为空");
        ThrowUtils.throwIf(StrUtil.isBlank(fuseKey), ErrorCode.PARAMS_ERROR, "保险丝键不能为空");
        return ResultUtils.success(standardService.resetFuseStyle(projectId, fuseKey));
    }
}
