package com.forcartech.service.system.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.model.entity.Role;
import com.forcartech.service.system.RoleService;
import com.forcartech.mapper.system.RoleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;

/**
 * @author damin
 * @description 针对表【sys_role(角色表)】的数据库操作Service实现
 * @createDate 2026-06-30 15:16:50
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoleServiceImpl extends ServiceImpl<RoleMapper, Role>
        implements RoleService {
    private final RoleMapper roleMapper;

    @Override
    public List<String> getRoleCodeByIds(Collection<Long> roleIdList) {
        if (CollUtil.isEmpty(roleIdList)) {
            log.warn("根据角色 id 集合获取角色代码列表失败,角色 id 为空");
            return List.of();
        }

        LambdaQueryWrapper<Role> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(Role::getId, roleIdList);
        List<Role> roleList = roleMapper.selectList(wrapper);

        if (CollUtil.isEmpty(roleList)) {
            log.warn("根据角色 id 集合获取角色代码列表失败,查询角色不存在,roleList={}", JSONUtil.toJsonStr(roleList));
            return List.of();
        }

        return roleList.stream().map(Role::getRoleCode).toList();
    }
}




