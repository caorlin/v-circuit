package com.forcartech.service.system;

import com.forcartech.model.entity.Role;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.Collection;
import java.util.List;

/**
 * @author zyj
 * @description 针对表【sys_role(角色表)】的数据库操作Service
 * @createDate 2026-06-30 15:16:50
 */
public interface RoleService extends IService<Role> {

    /**
     * 根据角色id获取角色代码列表
     *
     * @param roleIdList 角色id集合
     * @return 角色代码列表
     */
    List<String> getRoleCodeByIds(Collection<Long> roleIdList);
}
