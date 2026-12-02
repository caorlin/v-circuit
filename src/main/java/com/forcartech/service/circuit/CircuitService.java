package com.forcartech.service.circuit;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.model.dto.circuit.*;
import com.forcartech.model.dto.circuit.diagram.*;
import com.forcartech.model.vo.circuit.AiSplitPlanVO;
import com.forcartech.model.vo.circuit.CircuitDiagramListVO;
import com.forcartech.model.vo.circuit.CircuitDiagramMetaVO;
import com.forcartech.model.vo.circuit.CircuitDockingPluginVO;
import com.forcartech.model.vo.circuit.CircuitPinFunctionVO;
import com.forcartech.model.vo.circuit.CircuitWiresVO;
import com.forcartech.model.vo.circuit.SplitPlanVO;
import com.forcartech.model.vo.circuit.WireImportIssueVO;
import com.forcartech.model.vo.user.LoginUserVO;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * @author zyj
 * @date 2026/7/15 13:44
 * @description
 */
public interface CircuitService {
    /**
     * 创建电路
     *
     * @param projectId 项目ID
     * @param request   创建请求
     * @param loginUser 登录用户
     * @return 是否创建成功
     */
    Boolean createCircuit(Long projectId, DiagramCreateRequest request, LoginUserVO loginUser);

    /**
     * 获取线束接线列表
     *
     * @param request 查询请求
     * @return 线束接线列表
     */
    Page<CircuitWiresVO> listCircuitWires(CircuitWiresQueryRequest request);

    /**
     * 修改连接关系
     */
    Boolean updateCircuitWire(CircuitWiresUpdateRequest request);

    /**
     * 获取电路图列表
     *
     * @param projectId 项目ID
     * @param request   查询请求
     * @return 电路图列表
     */
    Page<CircuitDiagramListVO> getCircuitDiagramList(Long projectId, DiagramQueryRequest request);


    /**
     * 获取电路图
     *
     * @param projectId      项目ID
     * @param vehicleModelId 车型ID
     * @param diagramId      电路图ID
     * @return 电路图
     */
    String getCircuitDiagram(Long projectId, Long vehicleModelId, Long diagramId);

    /**
     * 获取电路图血缘元信息（编辑 / 查看页显示来源与「撤销这批拆分」入口）。
     *
     * @param projectId      项目ID
     * @param vehicleModelId 车型ID
     * @param diagramId      电路图ID
     * @return 血缘元信息：源图 id/名称、族内序号、同族张数、批次标识
     */
    CircuitDiagramMetaVO getCircuitDiagramMeta(Long projectId, Long vehicleModelId, Long diagramId);

    /**
     * 删除电路图
     *
     * @param projectId      项目ID
     * @param vehicleModelId 车型ID
     * @param diagramId      电路图ID
     * @return 是否删除成功
     */
    Boolean deleteCircuitDiagram(Long projectId, Long vehicleModelId, Long diagramId);

    /**
     * 修改电路图
     *
     * @param id      电路图ID
     * @param request 电路图修改请求
     * @return 是否修改成功
     */
    Boolean updateCircuitDiagram(Long id, DiagramUpdateRequest request);

    /**
     * 上传线束接线列表
     *
     * @param diagramId 电路图ID
     * @param file      文件
     * @return 是否上传成功
     */
    Boolean uploadCircuitWires(Long diagramId, MultipartFile file, LoginUserVO loginUserVO);

    /**
     * 获取电路图接线功能列表
     *
     * @param diagramId 电路图ID
     * @param request   查询请求
     * @return 接线功能列表
     */
    Page<CircuitPinFunctionVO> getCircuitPinFunctionList(Long diagramId, PinFunctionQueryRequest request);

    /**
     * 上传电路图针脚功能
     *
     * @param diagramId   电路图ID
     * @param file        文件
     * @param loginUserVO 登录用户
     * @return 是否上传成功
     */
    Boolean uploadCircuitPinFunction(Long diagramId, MultipartFile file, LoginUserVO loginUserVO);

    /**
     * 获取电路图插件列表
     *
     * @param diagramId 电路图ID
     * @param request   查询请求
     * @return 插件列表
     */
    Page<CircuitDockingPluginVO> getCircuitDockingPluginList(Long diagramId, DockingPluginQueryRequest request);

    /**
     * 上传电路图插件
     *
     * @param diagramId 电路图ID
     * @param file      文件
     * @param loginUser 登录用户
     * @return 是否上传成功
     */
    Boolean uploadCircuitDockingPlugin(Long diagramId, MultipartFile file, LoginUserVO loginUser);

    /**
     * 生成电路图
     *
     * @param diagramId 电路图ID
     * @return 电路任务id
     */
    String generateCircuitDiagram(Long diagramId);

    /**
     * 拆分规划（只读，不改源图 JSON 与 status）。
     *
     * @param diagramId 源电路图ID
     * @param request   规划请求（策略 / 关键词规则 / 语义键）
     * @return 拆分规划 VO（分组 / 冲突 / 容器冲突 / 未命中关键词 / 总元件数）
     */
    SplitPlanVO splitPlan(Long diagramId, SplitPlanRequest request);

    /**
     * AI 拆分计划（只读源图；仅落审计表，不改源图 JSON 与 status）。
     *
     * @param diagramId 源电路图ID
     * @param request   AI 计划请求（自然语言诉求 / 确定性基线策略）
     * @return AI 计划 VO（生效分区 / 影子对比计划 / 溯源 / 降级标记 / 未匹配种子 / 解释）
     */
    AiSplitPlanVO splitPlanByAi(Long diagramId, AiSplitPlanRequest request);

    /**
     * 拆分落库（单事务：任一产物非法或保存失败则整批不落库）。
     *
     * @param projectId 项目ID（新图落在该项目下）
     * @param request   落库请求（源图ID / 批次标识 / 分区快照）
     * @param loginUser 登录用户
     * @return 新建电路图 id 列表（顺序 = parts 顺序）
     */
    List<Long> applySplit(Long projectId, SplitApplyRequest request, LoginUserVO loginUser);

    /**
     * 按批次整批回滚拆分产物（源图不动）。
     *
     * @param projectId 项目ID
     * @param request   回滚请求（批次标识）
     * @param loginUser 登录用户
     * @return 被回滚的电路图 id 列表（与 apply 返回集合一致）
     */
    List<Long> rollbackSplit(Long projectId, SplitRollbackRequest request, LoginUserVO loginUser);

    /**
     * 删除线束接线
     *
     * @param request 删除请求
     * @return 是否删除成功
     */
    Boolean deleteCircuitWire(DeleteRequest request);

    /**
     * 新增线束接线
     *
     * @param diagramId 电路图ID
     * @param loginUser 登录用户
     * @param request   插入请求
     * @return 是否插入成功
     */
    Boolean insertCircuitWire(Long diagramId, LoginUserVO loginUser, CircuitWiresInsertRequest request);

    /**
     * 导出线束接线
     *
     * @param diagramId 电路图ID
     * @param response  响应对象
     * @return 导出文件
     */
    void exportCircuitWire(Long diagramId, HttpServletResponse response);

    /**
     * 导出电路图插件
     *
     * @param diagramId 电路图ID
     * @param response  响应对象
     */
    void exportCircuitDockingPlugin(Long diagramId, HttpServletResponse response);

    /**
     * 修改电路图对插关系
     *
     * @param diagramId 电路图ID
     * @param request   修改请求
     * @return 是否修改成功
     */
    Boolean updateCircuitDockingPlugin(Long diagramId, DockingPluginUpdateRequest request);

    /**
     * 保存电路图对插关系
     *
     * @param diagramId 电路图ID
     * @param request   保存请求
     * @param loginUser 登录用户
     * @return 是否保存成功
     */
    Boolean saveCircuitDockingPlugin(Long diagramId, DockingPluginSaveRequest request, LoginUserVO loginUser);

    /**
     * 删除电路图对插关系
     *
     * @param request 删除请求
     * @return 是否删除成功
     */
    Boolean deleteCircuitDockingPlugin(DeleteRequest request);

    /**
     * 验证线束接线
     *
     * @param projectId      项目ID
     * @param vehicleModelId 车型ID
     * @param file           文件
     * @return 验证结果
     */
    List<WireImportIssueVO> validCircuitWires(Long projectId, Long vehicleModelId, MultipartFile file);
}