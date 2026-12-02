package com.forcartech.service.project.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.common.constant.RoleConstant;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.mapper.project.ProjectMapper;
import com.forcartech.mapper.system.UserMapper;
import com.forcartech.mapper.system.UserProjectMapper;
import com.forcartech.model.dto.project.ProjectAddRequest;
import com.forcartech.model.dto.project.ProjectQueryRequest;
import com.forcartech.model.dto.project.ProjectUpdateRequest;
import com.forcartech.model.entity.Project;
import com.forcartech.model.entity.User;
import com.forcartech.model.entity.UserProject;
import com.forcartech.model.vo.project.ProjectVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.project.ProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author damin
 * @description 针对表【project(项目/空间表)】的数据库操作Service实现
 * @createDate 2026-07-28 11:16:10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectServiceImpl extends ServiceImpl<ProjectMapper, Project>
        implements ProjectService {
    private final UserMapper userMapper;
    private final UserProjectMapper userProjectMapper;

    @Override
    public Page<ProjectVO> getProjectList(ProjectQueryRequest request, LoginUserVO loginUser) {
        log.info("开始执行获取项目列表接口, loginUser={}", loginUser.getUsername());
        Long userId = loginUser.getId();
        List<UserProject> userProjectList = getUserProjectsByUserId(userId);
        Set<Long> projectIds = userProjectList.stream().map(UserProject::getProjectId).collect(Collectors.toSet());

        QueryWrapper<Project> queryWrapper = getQueryWrapper(request);
        if (!loginUser.getRoleCode().equals(RoleConstant.ROLE_SYSTEM_ADMIN)) {
            queryWrapper.lambda().in(Project::getId, projectIds);
        }
        Page<Project> page = page(new Page<>(request.getPageNum(), request.getPageSize()), queryWrapper);
        List<Project> records = page.getRecords();

        if (CollUtil.isEmpty(records)) {
            log.warn("获取项目列表为空");
            return new Page<>(request.getPageNum(), request.getPageSize());
        }

        // 获取创建者信息
        Set<Long> creatorIds = records.stream().map(Project::getCreatorId).collect(Collectors.toSet());
        List<User> users = userMapper.selectByIds(creatorIds);
        Map<Long, String> userIdRefUsernameMap = users.stream()
                .collect(Collectors.toMap(User::getId, User::getUsername, (x1, x2) -> x1));

        // 组装结果
        List<ProjectVO> result = records.stream().map(project -> {
            ProjectVO vo = new ProjectVO();
            BeanUtil.copyProperties(project, vo);
            vo.setCreator(userIdRefUsernameMap.get(project.getCreatorId()));
            return vo;
        }).toList();

        Page<ProjectVO> resultPage = new Page<>(request.getPageNum(), request.getPageSize());
        resultPage.setRecords(result);
        resultPage.setSize(page.getSize());
        resultPage.setTotal(page.getTotal());
        log.info("获取项目列表接口执行成功,total={}", resultPage.getTotal());
        return resultPage;
    }

    @Override
    public QueryWrapper<Project> getQueryWrapper(ProjectQueryRequest request) {
        QueryWrapper<Project> queryWrapper = new QueryWrapper<>();
        if (StrUtil.isNotBlank(request.getName())) {
            queryWrapper.like("name", request.getName());
        }
        if (StrUtil.isNotBlank(request.getStatus())) {
            queryWrapper.eq("status", request.getStatus());
        }
        queryWrapper.orderBy(StrUtil.isNotBlank(request.getSortField()), "descend".equals(request.getSortOrder()), request.getSortField());
        return queryWrapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean addProject(ProjectAddRequest request, Long creatorId) {
        log.info("开始执行添加项目接口,name={},creatorId={}", request.getName(), creatorId);

        Project project = new Project();
        project.setName(request.getName());
        project.setDescription(request.getDescription());
        project.setCreatorId(creatorId);
        project.setStatus(StrUtil.isNotBlank(request.getStatus()) ? request.getStatus() : "active");

        try {
            boolean result = save(project);
            if (!result) {
                log.error("添加项目接口执行失败,name={},creatorId={}", request.getName(), creatorId);
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "添加项目失败");
            }
            log.info("添加项目接口执行成功,projectId={},name={}", project.getId(), project.getName());
            return true;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("添加项目接口执行失败,name={},creatorId={}", request.getName(), creatorId, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "添加项目失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean updateProject(ProjectUpdateRequest request) {
        log.info("开始执行更新项目接口,id={}", request.getId());

        Project existingProject = getById(request.getId());
        if (ObjectUtil.isNull(existingProject)) {
            log.error("更新项目接口执行失败,项目不存在,id={}", request.getId());
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "项目不存在");
        }

        Project project = new Project();
        project.setId(request.getId());
        if (StrUtil.isNotBlank(request.getName())) {
            project.setName(request.getName());
        }
        if (StrUtil.isNotBlank(request.getDescription())) {
            project.setDescription(request.getDescription());
        }
        if (StrUtil.isNotBlank(request.getStatus())) {
            project.setStatus(request.getStatus());
        }

        try {
            boolean result = updateById(project);
            if (!result) {
                log.error("更新项目接口执行失败,id={}", request.getId());
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "更新项目失败");
            }
            log.info("更新项目接口执行成功,id={}", request.getId());
            return true;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("更新项目接口执行失败,id={}", request.getId(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "更新项目失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteProject(Long id) {
        log.info("开始执行删除项目接口,id={}", id);

        Project existingProject = getById(id);
        if (ObjectUtil.isNull(existingProject)) {
            log.error("删除项目接口执行失败,项目不存在,id={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "项目不存在");
        }

        try {
            boolean result = removeById(id);
            if (!result) {
                log.error("删除项目接口执行失败,id={}", id);
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "删除项目失败");
            }
            log.info("删除项目接口执行成功,id={}", id);
            return true;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("删除项目接口执行失败,id={}", id, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "删除项目失败");
        }
    }

    private List<UserProject> getUserProjectsByUserId(Long userId) {
        if (ObjectUtil.isNull(userId)) {
            return List.of();
        }
        LambdaQueryWrapper<UserProject> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(UserProject::getUserId, userId);
        return userProjectMapper.selectList(wrapper);
    }
}