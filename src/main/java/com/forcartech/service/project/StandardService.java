package com.forcartech.service.project;

import com.forcartech.model.dto.project.StandardFuseColorSaveRequest;
import com.forcartech.model.dto.project.StandardShapeStyleSaveRequest;
import com.forcartech.model.dto.project.StandardSymbolGenerateRequest;
import com.forcartech.model.dto.project.StandardSymbolGeometrySaveRequest;
import com.forcartech.model.vo.project.StandardVO;
import com.forcartech.model.vo.user.LoginUserVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author zyj
 * @date 2026/9/21 09:38
 * @description
 */
public interface StandardService {
    /**
     * 根据项目ID获取标准详情
     *
     * @param projectId 项目ID
     * @return 标准详情
     */
    StandardVO getStandardDetail(Long projectId);

    /**
     * 生成项目节点标准
     *
     * @param projectId 项目ID
     * @param request   生成标准请求
     * @param file      文件
     * @return 标准内容
     */
    String generateStandard(Long projectId, StandardSymbolGenerateRequest request, MultipartFile file);

    /**
     * 重置项目所有标准
     *
     * @param projectId 项目ID
     * @return 是否重置成功
     */
    Boolean resetAllStandard(Long projectId);

    /**
     * 重置项目标准
     *
     * @param projectId 项目ID
     * @param symbolKey 符号键
     * @return 是否重置成功
     */
    Boolean resetStandard(Long projectId, String symbolKey);

    /**
     * 保存项目节点标准样式
     *
     * @param projectId 项目ID
     * @param request   保存标准样式请求
     * @return 是否保存成功
     */
    Boolean saveShapeStyle(Long projectId, StandardShapeStyleSaveRequest request);

    /**
     * 保存项目保险丝标准颜色
     *
     * @param projectId 项目ID
     * @param request   保存标准颜色请求
     * @return 是否保存成功
     */
    Boolean saveFuseColor(Long projectId, StandardFuseColorSaveRequest request);

    /**
     * 保存项目符号几何（前端已把 SVG 解析成几何，原样落库，不调模型）
     *
     * @param projectId 项目ID
     * @param request   保存符号几何请求
     * @param loginUser 当前登录用户（校验是否已绑定该项目）
     * @return 是否保存成功
     */
    Boolean saveSymbolGeometry(Long projectId, StandardSymbolGeometrySaveRequest request, LoginUserVO loginUser);

    /**
     * 重置标准符号保险丝样式
     *
     * @param projectId 项目ID
     * @param fuseKey   保险丝键
     * @return 是否重置成功
     */
    Boolean resetFuseStyle(Long projectId, String fuseKey);
}
