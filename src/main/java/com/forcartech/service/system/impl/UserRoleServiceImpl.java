package com.forcartech.service.system.impl;

import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.model.entity.UserRole;
import com.forcartech.service.system.UserRoleService;
import com.forcartech.mapper.system.UserRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author damin
 * @description 针对表【sys_user_role(用户-角色对应关系表)】的数据库操作Service实现
 * @createDate 2026-06-30 15:16:27
 */
@Service
@RequiredArgsConstructor
public class UserRoleServiceImpl extends ServiceImpl<UserRoleMapper, UserRole>
        implements UserRoleService {
    private final UserRoleMapper userRoleMapper;

    @Override
    public List<UserRole> getByUserId(Long userId) {
        if (ObjectUtil.isNull(userId)) {
            log.warn("获取用户角色对应关系失败,用户id为空");
            return List.of();
        }

        LambdaQueryWrapper<UserRole> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(UserRole::getUserId, userId);
        return userRoleMapper.selectList(wrapper);
    }
}




