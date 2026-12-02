package com.forcartech.controller.system;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.annotation.OperationLog;
import com.forcartech.common.constant.RoleConstant;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.model.dto.user.UserAddRequest;
import com.forcartech.model.dto.user.UserLoginRequest;
import com.forcartech.model.dto.user.UserQueryRequest;
import com.forcartech.model.dto.user.UserUpdateRequest;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.model.vo.user.UserVO;
import com.forcartech.service.system.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * @author damin
 * @date 2026/6/30 10:20
 * @description
 **/
@RestController
@RequiredArgsConstructor
@RequestMapping("/user")
@Tag(name = "UserController", description = "用户模块")
public class UserController {
    private final UserService userService;

    @PostMapping("/login")
    @OperationLog
    @Operation(summary = "用户登录接口")
    public BaseResponse<LoginUserVO> userLogin(@RequestBody UserLoginRequest request) {
        String username = request.getUsername();
        String password = request.getPassword();
        ThrowUtils.throwIf(StrUtil.isBlank(username) || StrUtil.isBlank(password),
                ErrorCode.PARAMS_ERROR, "请输入用户名或密码");

        return ResultUtils.success(userService.userLogin(username, password));
    }

    @GetMapping("/get/login")
    @OperationLog
    @Operation(summary = "获取当前登录用户")
    public BaseResponse<LoginUserVO> getLoginUser() {
        return ResultUtils.success(userService.getLoginUser());
    }

    @GetMapping("/logout")
    @OperationLog
    @Operation(summary = "退出登录接口")
    public BaseResponse<Boolean> logout() {
        return ResultUtils.success(userService.logout());
    }

    @PostMapping("/list")
    @OperationLog
    @Operation(summary = "获取用户列表接口")
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Page<UserVO>> getUserList(@RequestBody UserQueryRequest request) {
        return ResultUtils.success(userService.getUserList(request));
    }

    @PostMapping("/add")
    @OperationLog
    @Operation(summary = "添加用户接口")
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Boolean> addUser(@RequestBody UserAddRequest request){
        String username = request.getUsername();
        String password = request.getPassword();
        ThrowUtils.throwIf(StrUtil.isBlank(username) || StrUtil.isBlank(password),
                ErrorCode.PARAMS_ERROR, "用户名或密码不能为空");
        ThrowUtils.throwIf(StrUtil.isBlank(request.getRoleCode()), ErrorCode.PARAMS_ERROR, "角色代码不能为空");

        return ResultUtils.success(userService.addUser(username, password, request.getRoleCode(), request.getProjectIds()));
    }

    @PostMapping("/update")
    @OperationLog
    @Operation(summary = "更新用户接口")
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Boolean> updateUser(@RequestBody UserUpdateRequest request){
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "用户id不能为空");
        ThrowUtils.throwIf(StrUtil.isBlank(request.getUsername()), ErrorCode.PARAMS_ERROR, "用户名不能为空");
        ThrowUtils.throwIf(RoleConstant.ROLE_SYSTEM_ADMIN.equals(request.getRoleCode()), ErrorCode.FORBIDDEN_ERROR, "不能将用户设置为系统管理员");

        return ResultUtils.success(userService.updateUser(request));
    }

    @DeleteMapping("/delete")
    @OperationLog
    @Operation(summary = "删除用户接口")
    @SaCheckRole(RoleConstant.ROLE_SYSTEM_ADMIN)
    public BaseResponse<Boolean> deleteUser(@RequestBody DeleteRequest request){
        Long id = request.getId();
        ThrowUtils.throwIf(id == null || id <= 0, ErrorCode.PARAMS_ERROR, "用户id不能为空");

        return ResultUtils.success(userService.deleteUser(id));
    }
}
