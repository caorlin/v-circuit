package com.forcartech.controller.project;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.model.dto.project.ProjectAddRequest;
import com.forcartech.model.dto.project.ProjectQueryRequest;
import com.forcartech.model.dto.project.ProjectUpdateRequest;
import com.forcartech.model.vo.project.ProjectVO;
import com.forcartech.common.constant.SystemConstant;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.project.ProjectService;
import cn.dev33.satoken.stp.StpUtil;
import com.forcartech.service.system.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * @author damin
 * @date 2026/7/28
 * @description 项目管理接口
 */
@RestController
@RequestMapping("/project")
@RequiredArgsConstructor
@Tag(name = "ProjectController", description = "项目管理接口")
public class ProjectController {
    private final ProjectService projectService;
    private final UserService userService;

    @PostMapping("/list")
    @Operation(summary = "获取项目列表接口")
    public BaseResponse<Page<ProjectVO>> getProjectList(@RequestBody ProjectQueryRequest request) {
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(projectService.getProjectList(request, loginUser));
    }

    @PostMapping("/add")
    @Operation(summary = "添加项目接口")
    public BaseResponse<Boolean> addProject(@RequestBody ProjectAddRequest request) {
        ThrowUtils.throwIf(StrUtil.isBlank(request.getName()), ErrorCode.PARAMS_ERROR, "项目名称不能为空");

        LoginUserVO loginUser = (LoginUserVO) StpUtil.getTokenSession().get(SystemConstant.USER_LOGIN_STATE);
        Long creatorId = loginUser.getId();
        return ResultUtils.success(projectService.addProject(request, creatorId));
    }

    @PostMapping("/update")
    @Operation(summary = "更新项目接口")
    public BaseResponse<Boolean> updateProject(@RequestBody ProjectUpdateRequest request) {
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "项目id不能为空");

        return ResultUtils.success(projectService.updateProject(request));
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除项目接口")
    public BaseResponse<Boolean> deleteProject(@RequestBody DeleteRequest request) {
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "项目id不能为空");

        return ResultUtils.success(projectService.deleteProject(id));
    }
}
