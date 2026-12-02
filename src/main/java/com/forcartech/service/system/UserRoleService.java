package com.forcartech.service.system;

import com.forcartech.model.entity.UserRole;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
* @author damin
* @description 针对表【sys_user_role(用户-角色对应关系表)】的数据库操作Service
* @createDate 2026-06-30 15:16:27
*/
public interface UserRoleService extends IService<UserRole> {

    /**
     * 根据用户id获取用户角色对应关系
     *
     * @param userId 用户id
     * @return 用户角色对应关系列表
     */
    List<UserRole> getByUserId(Long userId);
}
