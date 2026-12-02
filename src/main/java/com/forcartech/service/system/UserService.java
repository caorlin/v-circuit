package com.forcartech.service.system;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.model.dto.user.UserQueryRequest;
import com.forcartech.model.dto.user.UserUpdateRequest;
import com.forcartech.model.entity.User;
import com.baomidou.mybatisplus.extension.service.IService;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.model.vo.user.UserVO;

import java.util.List;

/**
 * @author damin
 * @description 针对表【sys_user】的数据库操作Service
 * @createDate 2026-06-30 09:29:58
 */
public interface UserService extends IService<User> {

    /**
     * 用户登录
     *
     * @param username 用户名
     * @param password 密码
     * @return 用户信息
     */
    LoginUserVO userLogin(String username, String password);

    /**
     * 获取当前登录用户信息
     *
     * @return 当前登录用户信息
     */
    LoginUserVO getLoginUser();

    /**
     * 退出登录接口
     *
     * @return
     */
    boolean logout();

    /**
     * 获取用户信息列表 根据条件查询
     *
     * @param request 查询条件
     * @return 用户信息列表
     */
    Page<UserVO> getUserList(UserQueryRequest request);

    /**
     * 获取SQL查询条件
     *
     * @param request 查询添加
     * @return SQL查询条件
     */
    QueryWrapper<User> getQueryWrapper(UserQueryRequest request);

    /**
     * 添加用户
     *
     * @param username 用户名
     * @param password 密码
     * @param roleCode 角色代码
     */
    Boolean addUser(String username, String password, String roleCode, List<Long> projectIds);

    /**
     * 更新用户
     *
     * @param request 更新用户请求参数
     */
    Boolean updateUser(UserUpdateRequest request);

    /**
     * 删除用户
     *
     * @param id 用户id
     */
    Boolean deleteUser(Long id);
}
