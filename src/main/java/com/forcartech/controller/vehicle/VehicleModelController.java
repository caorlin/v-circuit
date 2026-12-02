package com.forcartech.controller.vehicle;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.constant.SystemConstant;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.model.dto.vehicle.VehicleModelAddRequest;
import com.forcartech.model.dto.vehicle.VehicleModelQueryRequest;
import com.forcartech.model.dto.vehicle.VehicleModelUpdateRequest;
import com.forcartech.model.vo.vechicle.VehicleModelVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.vehicle.VehicleModelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * @author zyj
 * @date 2026/8/14 16:06
 * @description
 */
@RestController
@RequestMapping("/vehicle/model")
@Tag(name = "VehicleModelController", description = "车型管理接口")
@RequiredArgsConstructor
public class VehicleModelController {
    private final VehicleModelService vehicleModelService;

    @PostMapping("/list/{projectId}")
    @Operation(summary = "获取车型列表")
    @Parameter(name = "projectId", description = "项目ID", required = true, in = ParameterIn.PATH)
    public BaseResponse<Page<VehicleModelVO>> getVehicleModelList(@PathVariable Long projectId, @RequestBody VehicleModelQueryRequest request) {
        ThrowUtils.throwIf(projectId == null, ErrorCode.PARAMS_ERROR, "项目ID不能为空");
        return ResultUtils.success(vehicleModelService.listVehicleModel(projectId, request));
    }

    @PostMapping("/add")
    @Operation(summary = "新增车型接口")
    public BaseResponse<Boolean> addVehicleModel(@RequestBody VehicleModelAddRequest request) {
        ThrowUtils.throwIf(request.getProjectId() == null, ErrorCode.PARAMS_ERROR, "所属项目ID不能为空");
        ThrowUtils.throwIf(StrUtil.isBlank(request.getModelName()), ErrorCode.PARAMS_ERROR, "车型名称不能为空");

        LoginUserVO loginUser = (LoginUserVO) StpUtil.getTokenSession().get(SystemConstant.USER_LOGIN_STATE);
        Long creatorId = loginUser.getId();
        return ResultUtils.success(vehicleModelService.addVehicleModel(request, creatorId));
    }

    @PostMapping("/update")
    @Operation(summary = "更新车型接口")
    public BaseResponse<Boolean> updateVehicleModel(@RequestBody VehicleModelUpdateRequest request) {
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "车型id不能为空");

        return ResultUtils.success(vehicleModelService.updateVehicleModel(request));
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除车型接口")
    public BaseResponse<Boolean> deleteVehicleModel(@RequestBody DeleteRequest request) {
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "车型id不能为空");

        return ResultUtils.success(vehicleModelService.deleteVehicleModel(id));
    }

    @GetMapping("/option/{projectId}")
    public BaseResponse<List<VehicleModelVO>> getVehicleModelOption(@PathVariable Long projectId) {
        ThrowUtils.throwIf(projectId == null || projectId <= 0, ErrorCode.PARAMS_ERROR, "项目id不能为空");
        return ResultUtils.success(vehicleModelService.getVehicleModelOption(projectId));
    }
}
