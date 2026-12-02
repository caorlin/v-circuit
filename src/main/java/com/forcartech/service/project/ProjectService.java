package com.forcartech.service.project;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.forcartech.model.dto.project.ProjectAddRequest;
import com.forcartech.model.dto.project.ProjectQueryRequest;
import com.forcartech.model.dto.project.ProjectUpdateRequest;
import com.forcartech.model.entity.Project;
import com.forcartech.model.vo.project.ProjectVO;
import com.forcartech.model.vo.user.LoginUserVO;

/**
 * @author damin
 * @description 针对表【project(项目/空间表)】的数据库操作Service
 * @createDate 2026-07-28 11:16:10
 */
public interface ProjectService extends IService<Project> {

    /**
     * 获取项目列表 根据条件查询
     *
     * @param request 查询条件
     * @return 项目列表
     */
    Page<ProjectVO> getProjectList(ProjectQueryRequest request, LoginUserVO loginUser);

    /**
     * 获取SQL查询条件
     *
     * @param request 查询条件
     * @return SQL查询条件
     */
    QueryWrapper<Project> getQueryWrapper(ProjectQueryRequest request);

    /**
     * 添加项目
     *
     * @param request 添加项目请求参数
     * @param creatorId 创建者id
     * @return 是否成功
     */
    Boolean addProject(ProjectAddRequest request, Long creatorId);

    /**
     * 更新项目
     *
     * @param request 更新项目请求参数
     * @return 是否成功
     */
    Boolean updateProject(ProjectUpdateRequest request);

    /**
     * 删除项目
     *
     * @param id 项目id
     * @return 是否成功
     */
    Boolean deleteProject(Long id);
}
