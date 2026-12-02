package com.forcartech.service.system.impl;

import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.common.constant.RoleConstant;
import com.forcartech.common.constant.SystemConstant;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.mapper.project.ProjectMapper;
import com.forcartech.mapper.system.RoleMapper;
import com.forcartech.mapper.system.UserProjectMapper;
import com.forcartech.mapper.system.UserRoleMapper;
import com.forcartech.model.dto.user.UserQueryRequest;
import com.forcartech.model.dto.user.UserUpdateRequest;
import com.forcartech.model.entity.*;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.model.vo.role.RoleVO;
import com.forcartech.model.vo.user.UserVO;
import com.forcartech.service.system.UserService;
import com.forcartech.mapper.system.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author damin
 * @description 针对表【sys_user】的数据库操作Service实现
 * @createDate 2026-06-30 09:29:58
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl extends ServiceImpl<UserMapper, User>
        implements UserService {
    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final UserProjectMapper userProjectMapper;
    private final ProjectMapper projectMapper;

    @Override
    public LoginUserVO userLogin(String username, String password) {
        log.info("开始执行用户登录接口,username={}", username);

        if (username.length() < SystemConstant.USERNAME_MIN_LENGTH
                || password.length() < SystemConstant.PASSWORD_MIN_LENGTH) {
            log.error("用户名或密码格式不正确,username={}", username);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "用户名或密码格式不正确");
        }

        try {
            //获取加密后的密码
            String encryptPassword = getEncryptPassword(password);

            LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(User::getUsername, username)
                    .eq(User::getPassword, encryptPassword);
            User user = getOne(wrapper);
            if (ObjectUtil.isNull(user)) {
                log.error("用户不存在或密码错误,username={}", username);
                throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户不存在或密码错误");
            }
            //获取用户角色信息
            Role role = getUserRole(user.getId());
            //设置用户所属项目信息
            List<LoginUserVO.UserProjectVO> userProject = getUserProject(user.getId());

            //记录用户登录状态
            StpUtil.login(user.getId());
            LoginUserVO loginUserVO = getLoginUserVO(user);
            //设置用户所属项目
            loginUserVO.setUserProjectVO(userProject);
            //设置用户角色代码
            loginUserVO.setRoleCode(ObjectUtil.isNull(role) ? null : role.getRoleCode());
            StpUtil.getTokenSession().set(SystemConstant.USER_LOGIN_STATE, loginUserVO);

            log.info("登录成功,username={}", username);
            return loginUserVO;
        } catch (BusinessException e) {
            log.error("执行登录接口,登录失败,username={}", username, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "登录失败");
        }
    }

    @Override
    public LoginUserVO getLoginUser() {
        if (!StpUtil.isLogin()) {
            log.error("执行获取当前登录用户失败,用户未登录");
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }

        try {
            LoginUserVO currentUser = (LoginUserVO) StpUtil.getTokenSession().get(SystemConstant.USER_LOGIN_STATE);
            //获取最新的用户信息
            User user = getById(currentUser.getId());
            if (ObjectUtil.isNull(user)) {
                log.error("执行获取当前登录用户失败,用户不存在,username={}", currentUser.getUsername());
                throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
            }
            currentUser = getLoginUserVO(user);
            log.info("执行获取当前登录用户成功,username={}", currentUser.getUsername());
            return currentUser;
        } catch (BusinessException e) {
            log.error("执行获取当前登录用户失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "获取当前登录用户失败");
        }
    }

    @Override
    public boolean logout() {
        // 未登录时幂等处理，直接视为已退出，避免无 token 调用时报错
        if (!StpUtil.isLogin()) {
            log.info("执行退出登录接口，当前未登录，幂等返回成功");
            return true;
        }
        LoginUserVO loginUserVO = StpUtil.getTokenSession().get(SystemConstant.USER_LOGIN_STATE, new LoginUserVO());
        if (ObjectUtil.isNull(loginUserVO)) {
            log.error("执行退出登录接口失败,当前用户未登录");
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        //移除登录状态
        StpUtil.logout();

        log.info("执行退出登录接口，退出登录成功,username={}", loginUserVO.getUsername());
        return true;
    }

    @Override
    public Page<UserVO> getUserList(UserQueryRequest request) {
        log.info("开始执行获取用户列表接口");

        int pageNum = request.getPageNum();
        Integer pageSize = request.getPageSize();

        try {
            QueryWrapper<User> wrapper = getQueryWrapper(request);
            fillRoleQueryWrapper(wrapper, request.getRoleCode());

            //查询用户信息
            Page<User> page = new Page<>(pageNum, pageSize);
            Page<User> userPage = userMapper.selectPage(page, wrapper);
            List<User> userRecords = userPage.getRecords();
            Set<Long> userIdList = userRecords.stream().map(User::getId).collect(Collectors.toSet());

            //获取用户角色对应关系集合
            List<UserRole> userRoleList = getUserRoleListByUserIds(userIdList);
            Set<Long> roleIdList = userRoleList.stream().map(UserRole::getRoleId).collect(Collectors.toSet());

            //查询用户角色列表
            List<Role> roleList = getRoleList(roleIdList);

            //用户id -> 角色ids分组
            Map<Long, List<Long>> userIdRefRoleIdsMap = userRoleList.stream()
                    .collect(Collectors.groupingBy(UserRole::getUserId,
                            Collectors.mapping(UserRole::getRoleId, Collectors.toList())));
            //角色id映射角色信息
            Map<Long, Role> roleIdRefRoleMap = roleList.stream()
                    .collect(Collectors.toMap(Role::getId, Function.identity()));

            //组装结果
            List<UserVO> userVOList = userRecords.stream().map(user -> {
                UserVO userVO = new UserVO();
                BeanUtil.copyProperties(user, userVO);

                List<Long> roleIds = userIdRefRoleIdsMap.getOrDefault(user.getId(), List.of());
                List<RoleVO> roleVOList = new ArrayList<>();
                for (Long roleId : roleIds) {
                    Role role = roleIdRefRoleMap.get(roleId);
                    if (ObjectUtil.isNull(role)) {
                        continue;
                    }
                    RoleVO roleVO = new RoleVO();
                    BeanUtil.copyProperties(role, roleVO);
                    roleVOList.add(roleVO);
                }
                userVO.setRoleVOList(roleVOList);
                return userVO;
            }).toList();

            Page<UserVO> result = new Page<>();
            result.setRecords(userVOList);
            result.setTotal(userPage.getTotal());
            result.setCurrent(userPage.getCurrent());
            result.setSize(userPage.getSize());

            log.info("执行获取用户列表成功,result={}", JSONUtil.toJsonStr(result.getRecords()));
            return result;
        } catch (Exception e) {
            log.error("执行获取用户列表失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "操作失败");
        }
    }


    @Override
    public QueryWrapper<User> getQueryWrapper(UserQueryRequest request) {
        if (ObjectUtil.isNull(request)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请求参数为空");
        }

        String username = request.getUsername();
        String sortOrder = request.getSortOrder();
        String sortField = request.getSortField();

        QueryWrapper<User> queryWrapper = new QueryWrapper<>();
        queryWrapper.like(StrUtil.isNotBlank(username), "username", username)
                .orderBy(StrUtil.isNotBlank(sortField), "ascend".equals(sortOrder), sortField);

        return queryWrapper;
    }

    @Override
    @Transactional(rollbackFor = BusinessException.class)
    public Boolean addUser(String username, String password, String roleCode, List<Long> projectIds) {
        log.info("开始执行添加用户接口,username={},roleCode={}", username, roleCode);

        Role role = getRoleByCode(roleCode);
        if (ObjectUtil.isNull(role)) {
            log.error("执行添加用户接口失败,角色不存在,roleCode={}", roleCode);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "角色不存在");
        }
        User userDb = getUerByUserName(username);
        if (ObjectUtil.isNotNull(userDb)) {
            log.error("执行添加用户接口失败,用户已存在,username={}", username);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户已存在");
        }

        try {
            //保存用户信息
            User user = new User();
            user.setUsername(username);
            String encryptPassword = getEncryptPassword(password);
            user.setPassword(encryptPassword);
            save(user);

            //保存用户角色对应关系
            UserRole userRole = new UserRole();
            userRole.setUserId(user.getId());
            userRole.setRoleId(role.getId());
            userRoleMapper.insert(userRole);

            //保存用户所属项目
            saveUserProject(user.getId(), projectIds);

            log.info("添加用户成功,username={},roleCode={}", username, roleCode);
            return true;
        } catch (Exception e) {
            log.error("添加用户失败,username={},roleCode={}", username, roleCode, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "添加用户失败");
        }
    }

    private User getUerByUserName(String username) {
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(User::getUsername, username);
        return getOne(wrapper);
    }

    @Override
    @Transactional(rollbackFor = BusinessException.class)
    public Boolean updateUser(UserUpdateRequest request) {
        Long id = request.getId();
        String username = request.getUsername();
        String roleCode = request.getRoleCode();

        log.info("开始执行更新用户接口,id={},username={},roleCode={}", id, username, roleCode);
        User oldUser = getById(id);
        if (ObjectUtil.isNull(oldUser)) {
            log.error("更新用户失败,用户不存在,id={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        }
        //获取用户角色信息
        Role role = getUserRole(id);
        if (ObjectUtil.isNotNull(role) && role.getRoleCode().equals(RoleConstant.ROLE_SYSTEM_ADMIN)) {
            log.error("更新用户失败,系统管理员角色不能修改,id={}", id);
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "系统管理员角色不能修改");
        }

        try {
            User user = new User();
            user.setId(id);
            user.setUsername(username);
            if (StrUtil.isNotBlank(request.getPassword())) {
                user.setPassword(getEncryptPassword(request.getPassword()));
            }
            updateById(user);

            updateUserRole(id, roleCode);

            updateUserProject(id, request.getProjectIds());

            log.info("更新用户成功,id={},username={},roleCode={}", id, username, roleCode);
            return true;
        } catch (Exception e) {
            log.error("更新用户失败,id={},username={},roleCode={}", id, username, roleCode, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "更新用户失败");
        }
    }

    @Override
    @Transactional(rollbackFor = BusinessException.class)
    public Boolean deleteUser(Long id) {
        log.info("开始执行删除用户接口,id={}", id);
        User user = getById(id);
        if (ObjectUtil.isNull(user)) {
            log.error("删除用户失败,用户不存在,id={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "用户不存在");
        }
        Role role = getUserRole(id);
        if (ObjectUtil.isNotNull(role) && role.getRoleCode().equals(RoleConstant.ROLE_SYSTEM_ADMIN)){
            log.error("删除用户失败,系统管理员角色不能删除,id={}", id);
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "系统管理员角色不能删除");
        }

        try {
            removeById(id);
            LambdaQueryWrapper<UserRole> userRoleLambdaQueryWrapper = new LambdaQueryWrapper<>();
            userRoleLambdaQueryWrapper.eq(UserRole::getUserId, id);
            userRoleMapper.delete(userRoleLambdaQueryWrapper);

            log.info("删除用户成功,id={}", id);
            return true;
        } catch (Exception e) {
            log.error("删除用户失败,id={}", id, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "删除用户失败");
        }
    }

    private void updateUserProject(Long id, List<Long> projectIds) {
        if (CollUtil.isEmpty(projectIds)){
            return;
        }
        List<Project> projectList = projectMapper.selectList(new LambdaQueryWrapper<>());
        Set<Long> projectIdList = projectList.stream().map(Project::getId).collect(Collectors.toSet());
        List<UserProject> userProjectList = new ArrayList<>();
        projectIds.forEach(projectId -> {
            if (!projectIdList.contains(projectId)) {
                log.warn("执行更新用户接口,不存在的项目,projectId={}", projectId);
                return;
            }
            UserProject userProject = new UserProject();
            userProject.setUserId(id);
            userProject.setProjectId(projectId);
            userProjectList.add(userProject);
        });
       //先删除所有用户项目，然后在添加
        userProjectMapper.delete(new LambdaQueryWrapper<UserProject>().eq(UserProject::getUserId, id));
        userProjectMapper.insert(userProjectList);
    }

    private void saveUserProject(Long userId, List<Long> projectIds) {
        if (CollUtil.isEmpty(projectIds)){
            return;
        }
        List<Project> projects = projectMapper.selectList(new LambdaQueryWrapper<>());
        Set<Long> projectIdList = projects.stream().map(Project::getId).collect(Collectors.toSet());
        List<UserProject> userProjectList = new ArrayList<>();
        projectIds.forEach(projectId -> {
            if (!projectIdList.contains(projectId)) {
                log.warn("执行添加用户接口,不存在的项目,projectId={}", projectId);
                return;
            }
            UserProject userProject = new UserProject();
            userProject.setUserId(userId);
            userProject.setProjectId(projectId);
            userProjectList.add(userProject);
        });
        userProjectMapper.insert(userProjectList);
    }

    private LoginUserVO getLoginUserVO(User user) {
        if (ObjectUtil.isNull(user)) {
            return new LoginUserVO();
        }
        LoginUserVO loginUserVO = new LoginUserVO();
        BeanUtil.copyProperties(user, loginUserVO);
        //获取角色信息
        Role role = getUserRole(user.getId());
        loginUserVO.setRoleCode(ObjectUtil.isNull(role) ? null : role.getRoleCode());

        //获取token相关参数
        SaTokenInfo tokenInfo = StpUtil.getTokenInfo();
        loginUserVO.setSaTokenInfo(tokenInfo);

        return loginUserVO;
    }

    /**
     * 获取加密后的密码
     *
     * @param password 原始密码
     * @return 加密后的密码
     */
    private String getEncryptPassword(String password) {
        String salt = SystemConstant.SALT_USER_PASSWORD;
        return DigestUtils.md5DigestAsHex((password + salt).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 更新用户角色关系
     *
     * @param userId   用户id
     * @param roleCode 角色代码
     */
    private void updateUserRole(Long userId, String roleCode) {
        if (StrUtil.isBlank(roleCode)) {
            return;
        }

        Role role = getRoleByCode(roleCode);
        if (ObjectUtil.isNull(role)) {
            log.error("执行更新用户接口失败,角色不存在,roleCode={}", roleCode);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "角色不存在");
        }

        LambdaQueryWrapper<UserRole> userRoleLambdaQueryWrapper = new LambdaQueryWrapper<>();
        userRoleLambdaQueryWrapper.eq(UserRole::getUserId, userId);
        UserRole userRole = userRoleMapper.selectOne(userRoleLambdaQueryWrapper);
        if (ObjectUtil.isNull(userRole)) {
            userRole = new UserRole();
            userRole.setUserId(userId);
            userRole.setRoleId(role.getId());
            userRoleMapper.insert(userRole);
            return;
        }

        if (ObjectUtil.notEqual(userRole.getRoleId(), role.getId())) {
            userRoleMapper.delete(userRoleLambdaQueryWrapper);
            userRole.setRoleId(role.getId());
            userRoleMapper.insert(userRole);
        }
    }

    /**
     * 根据角色代码获取角色信息
     *
     * @param roleCode 角色代码
     * @return 角色信息
     */
    private Role getRoleByCode(String roleCode) {
        if (StrUtil.isBlank(roleCode)) {
            return null;
        }

        LambdaQueryWrapper<Role> roleLambdaQueryWrapper = new LambdaQueryWrapper<>();
        roleLambdaQueryWrapper.eq(Role::getRoleCode, roleCode);
        return roleMapper.selectOne(roleLambdaQueryWrapper);
    }

    /**
     * 根据角色条件过滤用户查询条件
     *
     * @param queryWrapper 用户查询条件
     * @param roleCode     角色代码
     */
    private void fillRoleQueryWrapper(QueryWrapper<User> queryWrapper, String roleCode) {
        if (StrUtil.isBlank(roleCode)) {
            return;
        }

        Role role = getRoleByCode(roleCode);
        if (ObjectUtil.isEmpty(role)) {
            queryWrapper.eq("id", -1);
            return;
        }

        LambdaQueryWrapper<UserRole> userRoleLambdaQueryWrapper = new LambdaQueryWrapper<>();
        userRoleLambdaQueryWrapper.eq(UserRole::getRoleId, role.getId());
        List<UserRole> userRoleList = userRoleMapper.selectList(userRoleLambdaQueryWrapper);
        if (CollUtil.isEmpty(userRoleList)) {
            queryWrapper.eq("id", -1);
            return;
        }

        Set<Long> userIdList = userRoleList.stream().map(UserRole::getUserId).collect(Collectors.toSet());
        queryWrapper.in("id", userIdList);
    }

    /**
     * 获取用户-角色对应关系集合
     *
     * @param userIdList 用户id列表
     */
    private List<UserRole> getUserRoleListByUserIds(Collection<Long> userIdList) {
        if (CollUtil.isEmpty(userIdList)) {
            return List.of();
        }
        //根据用户id获取角色id
        LambdaQueryWrapper<UserRole> userRoleLambdaQueryWrapper = new LambdaQueryWrapper<>();
        userRoleLambdaQueryWrapper.in(UserRole::getUserId, userIdList);
        return userRoleMapper.selectList(userRoleLambdaQueryWrapper);
    }

    /**
     * 获取用户角色列表
     *
     * @return 用户角色列表
     */
    private List<Role> getRoleList(Collection<Long> roleIdList) {
        if (CollUtil.isEmpty(roleIdList)) {
            return List.of();
        }

        LambdaQueryWrapper<Role> roleLambdaQueryWrapper = new LambdaQueryWrapper<>();
        roleLambdaQueryWrapper.in(Role::getId, roleIdList);
        return roleMapper.selectList(roleLambdaQueryWrapper);
    }


    /**
     * 根据用户id获取用户所属项目信息
     *
     * @param id 用户id
     * @return 用户所属项目信息
     */
    private List<LoginUserVO.UserProjectVO> getUserProject(Long id) {
        //根据用户id获取用户所属项目信息
        LambdaQueryWrapper<UserProject> userProjectLambdaQueryWrapper = new LambdaQueryWrapper<>();
        userProjectLambdaQueryWrapper.eq(UserProject::getUserId, id);
        List<UserProject> userProjectList = userProjectMapper.selectList(userProjectLambdaQueryWrapper);
        if (CollUtil.isEmpty(userProjectList)) {
            return List.of();
        }

        //根据项目id获取项目信息
        Set<Long> projectIdList = userProjectList.stream().map(UserProject::getProjectId).collect(Collectors.toSet());
        LambdaQueryWrapper<Project> projectLambdaQueryWrapper = new LambdaQueryWrapper<>();
        projectLambdaQueryWrapper.in(Project::getId, projectIdList);
        List<Project> projectList = projectMapper.selectList(projectLambdaQueryWrapper);
        return projectList.stream().map(project ->
                LoginUserVO.UserProjectVO.builder()
                        .id(project.getId())
                        .projectName(project.getName())
                        .build()
        ).toList();
    }

    private Role getUserRole(Long userId) {
        //根据用户id获取用户-角色信息
        LambdaQueryWrapper<UserRole> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(UserRole::getUserId, userId);
        UserRole userRole = userRoleMapper.selectOne(wrapper);
        if (ObjectUtil.isNull(userRole)) {
            log.warn("用户角色信息为空,userId={}", userId);
            return null;
        }

        //根据角色id获取角色信息
        LambdaQueryWrapper<Role> roleLambdaQueryWrapper = new LambdaQueryWrapper<>();
        roleLambdaQueryWrapper.eq(Role::getId, userRole.getRoleId());
        Role role = roleMapper.selectOne(roleLambdaQueryWrapper);
        if (ObjectUtil.isNull(role)) {
            log.warn("用户角色信息为空,userId={}", userId);
            return null;
        }
        return role;
    }
}




