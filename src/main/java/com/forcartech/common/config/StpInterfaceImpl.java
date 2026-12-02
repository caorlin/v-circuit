package com.forcartech.common.config;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.stp.StpInterface;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import com.forcartech.common.constant.SystemConstant;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.model.entity.User;
import com.forcartech.model.entity.UserRole;
import com.forcartech.service.system.RoleService;
import com.forcartech.service.system.UserRoleService;
import com.forcartech.service.system.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author zyj
 * @date 2026/7/2 08:56
 * @description
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class StpInterfaceImpl implements StpInterface {
    private final UserService userService;
    private final UserRoleService userRoleService;
    private final RoleService roleService;

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        return List.of();
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        //先查缓存
        String[] roleArray = SaManager.getSaTokenDao().getObject(SystemConstant.SATOKEN_USER_LOGIN_ROLE_KEY + loginId, String[].class);
        List<String> roleList = roleArray == null ? List.of() : Arrays.asList(roleArray);
        if (CollUtil.isEmpty(roleList)) {
            //获取用户信息
            User user = userService.getById(String.valueOf(loginId));
            if (ObjectUtil.isNull(user)) {
                log.error("用户不存在,id={}", loginId);
                throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
            }
            //获取用户-角色对应关系
            List<UserRole> userRoleList = userRoleService.getByUserId(user.getId());
            Set<Long> roleIdList = userRoleList.stream().map(UserRole::getRoleId).collect(Collectors.toSet());

            //获取权限代码
            roleList = roleService.getRoleCodeByIds(roleIdList);

            SaManager.getSaTokenDao().setObject(SystemConstant.SATOKEN_USER_LOGIN_ROLE_KEY + loginId, roleList, 60 * 60 * 24 * 30);
        }

        return roleList;
    }
}
