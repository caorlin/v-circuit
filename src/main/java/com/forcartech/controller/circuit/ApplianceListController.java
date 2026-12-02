package com.forcartech.controller.circuit;

import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.model.dto.circuit.ApplianceListUpdateRequest;
import com.forcartech.model.dto.circuit.ApplianceListRequest;
import com.forcartech.model.vo.circuit.ApplianceListVO;
import com.forcartech.model.vo.circuit.ApplianceListItemVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.ApplianceListItemService;
import com.forcartech.service.circuit.ApplianceListService;
import com.forcartech.service.system.UserService;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author zyj
 * @date 2026/7/16 11:39
 * @description
 */
@RestController
@RequestMapping("/circuit/appliance/list")
@RequiredArgsConstructor
@Tag(name = "CircuitApplianceListController", description = "电器清单管理接口")
public class ApplianceListController {
    private final ApplianceListService applianceListService;
    private final UserService userService;
    private final ApplianceListItemService applianceListItemService;

    @PostMapping("/upload/{projectId}/{vehicleModelId}")
    @Operation(summary = "上传电器清单接口")
    @Parameters({
            @Parameter(name = "file", description = "上传的文件", required = true),
            @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "vehicleModelId", description = "车型id", required = true, in = ParameterIn.PATH)
    })
    public BaseResponse<Boolean> uploadApplianceList(@RequestPart MultipartFile file,
                                                     @PathVariable Long projectId,
                                                     @PathVariable Long vehicleModelId) {
        ThrowUtils.throwIf(file.isEmpty(), ErrorCode.PARAMS_ERROR, "请选择上传的文件");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择所属项目");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(vehicleModelId), ErrorCode.PARAMS_ERROR, "请输入所属车型");

        LoginUserVO loginUser = userService.getLoginUser();

        return ResultUtils.success(applianceListService.uploadApplianceList(file, projectId, vehicleModelId, loginUser));
    }

    @PostMapping("/get/list/{projectId}/{vehicleModelId}")
    @Operation(summary = "获取电器清单详情接口")
    @Parameters({
            @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "vehicleModelId", description = "车型id", required = true, in = ParameterIn.PATH)
    })
    public BaseResponse<Page<ApplianceListItemVO>> getApplianceLists(@PathVariable Long projectId,
                                                                     @PathVariable Long vehicleModelId,
                                                                     @RequestBody ApplianceListRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择所属项目");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(vehicleModelId), ErrorCode.PARAMS_ERROR, "请输入所属车型");

        return ResultUtils.success(applianceListService.getApplianceLists(projectId, vehicleModelId, request));
    }

    @GetMapping("/get/{projectId}/{vehicleModelId}")
    @Operation(summary = "获取电器清单接口")
    @Parameters({
            @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "vehicleModelId", description = "车型id", required = true, in = ParameterIn.PATH)
    })
    public BaseResponse<List<ApplianceListVO>> getApplianceList(@PathVariable Long projectId,
                                                                @PathVariable Long vehicleModelId) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择所属项目");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(vehicleModelId), ErrorCode.PARAMS_ERROR, "请输入所属车型");

        return ResultUtils.success(applianceListService.getApplianceList(projectId, vehicleModelId));
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除电器清单接口")
    public BaseResponse<Boolean> deleteApplianceList(@RequestBody DeleteRequest request) {
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "");
        return ResultUtils.success(applianceListService.deleteApplianceList(id));
    }

    @PutMapping("/update")
    @Operation(summary = "更新电器清单接口")
    public BaseResponse<Boolean> updateApplianceList(@RequestBody ApplianceListUpdateRequest request) {
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "");
        return ResultUtils.success(applianceListService.updateApplianceList(request));
    }

    @DeleteMapping("/delete/item")
    @Operation(summary = "删除电器清单项接口")
    public BaseResponse<Boolean> deleteApplianceListItem(@RequestBody DeleteRequest request){
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "");
        return ResultUtils.success(applianceListItemService.deleteApplianceListItem(id));
    }

    @PostMapping("/export/{projectId}/{vehicleModelId}")
    @Operation(summary = "导出电器清单接口")
    public void exportApplianceList(@PathVariable Long projectId,
                                    @PathVariable Long vehicleModelId,
                                    HttpServletResponse response) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择所属项目");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(vehicleModelId), ErrorCode.PARAMS_ERROR, "请输入所属车型");
        applianceListService.exportApplianceList(projectId, vehicleModelId, response);
    }

    @GetMapping("/download/template")
    @Operation(summary = "下载电器清单模板接口")
    public void downloadApplianceTemplate(HttpServletResponse response){
        applianceListService.downloadApplianceTemplate(response);
    }
}
