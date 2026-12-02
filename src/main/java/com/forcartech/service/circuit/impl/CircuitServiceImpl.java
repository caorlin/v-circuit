package com.forcartech.service.circuit.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forcartech.ai.tools.CircuitGraphJsonValidatorTool;
import com.forcartech.common.config.CircuitSplitProperties;
import com.forcartech.common.constant.RoleConstant;
import com.forcartech.common.core.split.AiPlanPlanner;
import com.forcartech.common.core.split.CircuitGraphCutter;
import com.forcartech.common.core.split.CircuitTracePlanner;
import com.forcartech.common.core.split.ContainerPlanner;
import com.forcartech.common.core.split.FunctionSystemPlanner;
import com.forcartech.common.core.split.PowerRailPlanner;
import com.forcartech.common.core.split.SemanticClusterPlanner;
import com.forcartech.common.core.split.SplitGraph;
import com.forcartech.common.core.split.SplitGraphSource;
import com.forcartech.common.core.split.SplitPlanAssembler;
import com.forcartech.common.core.split.SplitPlanner;
import com.forcartech.common.core.split.model.AiPlanResult;
import com.forcartech.common.core.split.model.SplitPlan;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.common.util.ExcelUtil;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.mapper.file.CircuitNodePinFunctionMapper;
import com.forcartech.mapper.system.UserProjectMapper;
import com.forcartech.model.dto.circuit.*;
import com.forcartech.model.dto.circuit.diagram.*;
import com.forcartech.model.entity.*;
import com.forcartech.model.enums.CircuitDiagramStatusEnum;
import com.forcartech.model.enums.SplitStrategyEnum;
import com.forcartech.model.vo.circuit.*;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.*;
import com.forcartech.service.system.UserService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.core.color.WireColorParseResult;
import com.forcartech.common.core.color.WireColorResolver;
import com.forcartech.common.core.color.WireColorStatus;
import com.forcartech.service.project.ProjectService;
import com.forcartech.service.vehicle.VehicleModelService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigInteger;
import java.util.*;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.forcartech.common.constant.ExcelConstant.CIRCUIT_DOCKING_PLUGIN_TABLE_SHEET_NAME;
import static com.forcartech.common.constant.ExcelConstant.CIRCUIT_WIRE_TABLE_SHEET_NAME;
import static com.forcartech.common.constant.CircuitConstant.DOCKING_CONNECTOR_SYMBOL;
import static com.forcartech.model.enums.WireImportIssueEnum.*;

/**
 * @author zyj
 * @date 2026/7/15 13:45
 * @description
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CircuitServiceImpl implements CircuitService {
    /**
     * apply 单次最多分区数（与接口文档逐字一致）
     */
    private static final int MAX_SPLIT_PARTS = 20;
    /**
     * 分区名落库长度上限（超长截断并打 warn，不报错）
     */
    private static final int DIAGRAM_NAME_MAX_LENGTH = 200;
    /**
     * 本轮支持的拆分策略（M3 AI_PLAN 需显式 opt-in，见 resolveStrategy）
     */
    private static final Set<SplitStrategyEnum> SUPPORTED_SPLIT_STRATEGIES =
            Set.of(SplitStrategyEnum.KEYWORD, SplitStrategyEnum.SEMANTIC,
                    SplitStrategyEnum.POWER_RAIL, SplitStrategyEnum.CONTAINER,
                    SplitStrategyEnum.FUNCTION);

    private final CircuitAsyncService circuitAsyncService;
    private final CircuitWiresService circuitWiresService;
    private final ProjectService projectService;
    private final VehicleModelService vehicleModelService;
    private final CircuitDiagramService circuitDiagramService;
    private final CircuitPinFunctionService circuitPinFunctionService;
    private final CircuitDockingPluginService circuitDockingPluginService;
    private final UserService userService;
    private final WireColorResolver wireColorResolver;
    private final CircuitNodesService circuitNodesService;
    private final DictWireColorService dictWireColorService;
    private final CircuitNodePinFunctionMapper nodePinFunctionMapper;

    /**
     * 项目归属校验：查 sys_user_project
     */
    private final UserProjectMapper userProjectMapper;
    /**
     * 产物闸门（形态 A 走 validate；形态 B 走结构化复解析）
     */
    private final CircuitGraphJsonValidatorTool circuitGraphJsonValidatorTool;
    /**
     * L1 计划器（KEYWORD）
     */
    private final SplitPlanner tracePlanner = new CircuitTracePlanner();
    /**
     * L1 计划器（SEMANTIC）
     */
    private final SplitPlanner semanticPlanner = new SemanticClusterPlanner();
    /**
     * L1 计划器（POWER_RAIL，M2）
     */
    private final SplitPlanner powerRailPlanner = new PowerRailPlanner();
    /**
     * L1 计划器（CONTAINER，M2）
     */
    private final SplitPlanner containerPlanner = new ContainerPlanner();
    /**
     * L1 计划器（FUNCTION，M4：按功能系统分组，公共节点纳入不穿透）
     */
    private final SplitPlanner functionPlanner = new FunctionSystemPlanner();
    /**
     * L2 切图内核（唯一实现，不调用布局引擎）
     */
    private final CircuitGraphCutter circuitGraphCutter = new CircuitGraphCutter();
    /**
     * M3：AI 计划编排器（仅 {@code /ai} 端点或显式 {@code planner=ai} 时使用；默认路径不触碰模型，S5）
     */
    private final AiPlanPlanner aiPlanPlanner;
    /**
     * M3：AI 计划审计写入（DDL 只出脚本不执行，S7；失败不阻断计划返回）
     */
    private final CircuitSplitPlanAuditService circuitSplitPlanAuditService;
    /**
     * M3：拆分配置（{@code planner} 档位 / {@code shadow-mode} / 超时，S4/S5/S9）
     */
    private final CircuitSplitProperties splitProperties;
    private final ApplianceListItemService applianceListItemService;

    @Override
    public Boolean createCircuit(Long projectId, DiagramCreateRequest request, LoginUserVO loginUser) {
        log.info("开始执行创建电路图接口,projectId={},vehicleModelId={}", projectId, request.getVehicleModelId());
        CircuitDiagram circuitDiagram = new CircuitDiagram();
        circuitDiagram.setCreatedBy(loginUser.getId());
        circuitDiagram.setProjectId(projectId);
        circuitDiagram.setVehicleModelId(request.getVehicleModelId());
        circuitDiagram.setDiagramName(request.getName());
        // 人工创建的电路图默认未开始，后续生成/更新流程再推进状态
        circuitDiagram.setStatus(CircuitDiagramStatusEnum.NOT_STARTED.getStatus());
        boolean result = circuitDiagramService.save(circuitDiagram);
        if (!result) {
            log.error("创建电路图接口执行失败,projectId={},vehicleModelId={}", projectId, request.getVehicleModelId());
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "创建电路图失败");
        }
        return result;
    }

    @Override
    public Page<CircuitWiresVO> listCircuitWires(CircuitWiresQueryRequest request) {
        Long diagramId = request.getDiagramId();
        int pageNum = request.getPageNum();
        Integer pageSize = request.getPageSize();

        LambdaQueryWrapper<CircuitWires> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitWires::getDiagramId, diagramId)
                .orderByDesc(CircuitWires::getCreateTime);
        Page<CircuitWires> page = new Page<>(pageNum, pageSize);
        Page<CircuitWires> wiresPage = circuitWiresService.page(page, wrapper);
        List<CircuitWires> wiresRecords = wiresPage.getRecords();

        if (CollUtil.isEmpty(wiresRecords)) {
            return new Page<>();
        }

        Set<Long> projectIdSet = wiresRecords.stream()
                .map(CircuitWires::getProjectId)
                .collect(Collectors.toSet());
        Set<Long> vehicleModelIdSet = wiresRecords.stream()
                .map(CircuitWires::getVehicleModelId)
                .collect(Collectors.toSet());
        Set<Long> creatorIdSet = wiresRecords.stream()
                .map(CircuitWires::getCreatorId)
                .collect(Collectors.toSet());

        final Map<Long, String> projectIdNameMap;
        if (CollUtil.isNotEmpty(projectIdSet)) {
            List<Project> projectList = projectService.listByIds(projectIdSet);
            projectIdNameMap = projectList.stream()
                    .collect(Collectors.toMap(Project::getId, Project::getName));
        } else {
            projectIdNameMap = Map.of();
        }

        final Map<Long, String> vehicleModelIdNameMap;
        if (CollUtil.isNotEmpty(vehicleModelIdSet)) {
            List<VehicleModel> vehicleModelList = vehicleModelService.listByIds(vehicleModelIdSet);
            vehicleModelIdNameMap = vehicleModelList.stream()
                    .collect(Collectors.toMap(VehicleModel::getId, VehicleModel::getModelName));
        } else {
            vehicleModelIdNameMap = Map.of();
        }

        final Map<Long, String> creatorIdNameMap;
        if (CollUtil.isNotEmpty(creatorIdSet)) {
            List<User> creatorList = userService.listByIds(creatorIdSet);
            creatorIdNameMap = creatorList.stream()
                    .collect(Collectors.toMap(User::getId, User::getUsername));
        } else {
            creatorIdNameMap = Map.of();
        }

        List<CircuitWiresVO> wiresVOList = wiresRecords.stream().map(wire -> {
            CircuitWiresVO vo = new CircuitWiresVO();
            BeanUtil.copyProperties(wire, vo);
            vo.setProjectName(projectIdNameMap.getOrDefault(wire.getProjectId(), ""));
            vo.setVehicleModelName(vehicleModelIdNameMap.getOrDefault(wire.getVehicleModelId(), ""));
            vo.setCreator(creatorIdNameMap.getOrDefault(wire.getCreatorId(), ""));
            return vo;
        }).toList();
        Page<CircuitWiresVO> result = new Page<>();
        result.setRecords(wiresVOList);
        result.setTotal(wiresPage.getTotal());
        result.setCurrent(wiresPage.getCurrent());
        result.setSize(wiresPage.getSize());
        return result;
    }

    @Override
    public Boolean updateCircuitWire(CircuitWiresUpdateRequest request) {
        CircuitWires wires = circuitWiresService.getById(request.getId());
        if (ObjectUtil.isNull(wires)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "连接关系数据不存在");
        }
        BeanUtil.copyProperties(request, wires, "id", "projectId", "vehicleModelId", "createTime", "isDelete");
        return circuitWiresService.updateById(wires);
    }

    @Override
    public Page<CircuitDiagramListVO> getCircuitDiagramList(Long projectId, DiagramQueryRequest request) {
        log.info("开始执行获取电路图数据接口,projectId={}", projectId);
        ensureProjectBound(projectId, userService.getLoginUser(), "无权查看该项目的电路图");
        String diagramName = request.getName();
        boolean treeMode = Boolean.TRUE.equals(request.getTreeMode());
        Long rootFilter = request.getSourceDiagramId() == null || request.getSourceDiagramId() <= 0
                ? null : request.getSourceDiagramId();
        Page<CircuitDiagram> diagramPage = new Page<>(request.getPageNum(), request.getPageSize());
        //查询电路图结果
        LambdaQueryWrapper<CircuitDiagram> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitDiagram::getProjectId, projectId)
                .like(CharSequenceUtil.isNotBlank(diagramName), CircuitDiagram::getDiagramName, diagramName)
                .eq(request.getVehicleModelId() != null && request.getVehicleModelId() > 0, CircuitDiagram::getVehicleModelId, request.getVehicleModelId())
                // 折叠模式只出根图（分页天然按根图计数，一族不会被页边界切开）；
                // 传了 sourceDiagramId 则是「展开这一族」，此时不再限制根图。两个条件都收在 projectId 内，不越项目。
                .isNull(treeMode && rootFilter == null, CircuitDiagram::getSourceDiagramId)
                .eq(rootFilter != null, CircuitDiagram::getSourceDiagramId, rootFilter)
                // 列表页把「源图 → 拆分产物」显示成树：按族聚簇排序（族的 id 倒序=新的族在前，
                // 族内 id 正序=雪花 id 保证源图排在它拆出的那些图前面），避免父子被分页切开。
                // 用 last 而不是 orderByDesc(createTime)，因为分页拦截器把 LIMIT 拼在整条 SQL 之后。
                // ⚠ 这条查询不能再出现别的 ORDER BY：以后加排序必须拼进同一个 last() 里。
                .last("ORDER BY COALESCE(source_diagram_id, id) DESC, id ASC");
        Page<CircuitDiagram> circuitDiagramPage = circuitDiagramService.page(diagramPage, wrapper);
        List<CircuitDiagram> circuitDiagramList = circuitDiagramPage.getRecords();
        if (CollUtil.isEmpty(circuitDiagramList)) {
            log.warn("获取电路图数据失败,电路图数据不存在,projectId={}", projectId);
            return new Page<>();
        }

        //获取车型信息
        Set<Long> vehicleModelIds = circuitDiagramList.stream().map(CircuitDiagram::getVehicleModelId).collect(Collectors.toSet());
        List<VehicleModel> vehicleModels = vehicleModelService.listByIds(vehicleModelIds);
        Map<Long, VehicleModel> vehicleModelIdRefVehicleMap = vehicleModels.stream().collect(Collectors.toMap(VehicleModel::getId, Function.identity(), (x1, x2) -> x1));

        //获取创建人信息
        Set<Long> creatorIds = circuitDiagramList.stream().map(CircuitDiagram::getCreatedBy).collect(Collectors.toSet());
        List<User> users = userService.listByIds(creatorIds);
        Map<Long, String> creatorIdRefUsernameMap = users.stream().collect(Collectors.toMap(User::getId, User::getUsername, (x1, x2) -> x1));

        // 折叠模式的「已拆成 N 张」计数：只取 id + source_diagram_id 两列，不碰 diagram_json 大字段
        Map<Long, Integer> splitCountByRoot = treeMode && rootFilter == null
                ? countSplitPartsByRoot(projectId) : Map.of();

        // 组装结果
        List<CircuitDiagramListVO> result = circuitDiagramList.stream().map(circuitDiagram -> {
            CircuitDiagramListVO vo = new CircuitDiagramListVO();
            vo.setId(circuitDiagram.getId());
            vo.setName(circuitDiagram.getDiagramName());
            vo.setVehicleModelName(vehicleModelIdRefVehicleMap.getOrDefault(circuitDiagram.getVehicleModelId(), new VehicleModel()).getModelName());
            vo.setCreatorName(creatorIdRefUsernameMap.getOrDefault(circuitDiagram.getCreatedBy(), "未知"));
            vo.setCreateTime(circuitDiagram.getCreateTime());
            vo.setUpdateTime(circuitDiagram.getUpdateTime());
            CircuitDiagramStatusEnum statusEnum = CircuitDiagramStatusEnum.getByStatus(circuitDiagram.getStatus());
            vo.setStatus(statusEnum == null ? "" : statusEnum.getStatus());
            vo.setStatusDesc(statusEnum == null ? "" : statusEnum.getDesc());
            // 拆分血缘：前端列表页据此拼「源图 → 拆分产物」的树，splitGroup 供按批次折叠/回滚。
            // 必须原样透出 null（不给 0 / 空串），前端按 null 判根节点。
            vo.setSourceDiagramId(circuitDiagram.getSourceDiagramId());
            vo.setSplitGroup(circuitDiagram.getSplitGroup());
            vo.setSplitCount(splitCountByRoot.get(circuitDiagram.getId()));
            return vo;
        }).toList();

        Page<CircuitDiagramListVO> resultPage = new Page<>(circuitDiagramPage.getCurrent(), circuitDiagramPage.getSize());
        resultPage.setRecords(result);
        resultPage.setTotal(circuitDiagramPage.getTotal());
        return resultPage;
    }

    /**
     * 项目内「每个源图 → 已拆出几张子图」的计数。
     *
     * <p>只 select 两列，避免把 {@code diagram_json} 大字段拉进内存；
     * 源图已被删除的子图也会计入，但它挂不到任何根行上（根行不在结果里），前端按「落单当根节点」兜底。
     */
    private Map<Long, Integer> countSplitPartsByRoot(Long projectId) {
        LambdaQueryWrapper<CircuitDiagram> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(CircuitDiagram::getId, CircuitDiagram::getSourceDiagramId)
                .eq(CircuitDiagram::getProjectId, projectId)
                .isNotNull(CircuitDiagram::getSourceDiagramId);
        LinkedHashMap<Long, Integer> counts = new LinkedHashMap<>();
        for (CircuitDiagram part : circuitDiagramService.list(wrapper)) {
            if (part.getSourceDiagramId() != null) {
                counts.merge(part.getSourceDiagramId(), 1, Integer::sum);
            }
        }
        return counts;
    }

    @Override
    public String getCircuitDiagram(Long projectId, Long vehicleModelId, Long diagramId) {
        log.info("开始获取电路图数据,projectId={},vehicleModelId={},diagramId={}", projectId, vehicleModelId, diagramId);
        ensureProjectBound(projectId, userService.getLoginUser(), "无权查看该项目的电路图");
        LambdaQueryWrapper<CircuitDiagram> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitDiagram::getProjectId, projectId)
                .eq(CircuitDiagram::getVehicleModelId, vehicleModelId)
                .eq(CircuitDiagram::getId, diagramId);
        CircuitDiagram circuitDiagram = circuitDiagramService.getOne(wrapper);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.info("获取电路图数据失败,电路图数据不存在,projectId={},vehicleModelId={},diagramId={}", projectId, vehicleModelId, diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }
        log.info("获取电路图数据成功,projectId={},vehicleModelId={},diagramId={}", projectId, vehicleModelId, diagramId);
        return circuitDiagram.getDiagramJson();
    }

    @Override
    public CircuitDiagramMetaVO getCircuitDiagramMeta(Long projectId, Long vehicleModelId, Long diagramId) {
        log.info("开始获取电路图血缘信息,projectId={},vehicleModelId={},diagramId={}", projectId, vehicleModelId, diagramId);
        ensureProjectBound(projectId, userService.getLoginUser(), "无权查看该项目的电路图");
        CircuitDiagram diagram = loadDiagramInProject(projectId, vehicleModelId, diagramId);

        CircuitDiagramMetaVO vo = new CircuitDiagramMetaVO();
        vo.setId(diagram.getId());
        vo.setName(diagram.getDiagramName());
        vo.setStatus(diagram.getStatus());
        CircuitDiagramStatusEnum statusEnum = CircuitDiagramStatusEnum.getByStatus(diagram.getStatus());
        vo.setStatusDesc(statusEnum == null ? "" : statusEnum.getDesc());
        vo.setProjectId(diagram.getProjectId());
        vo.setVehicleModelId(diagram.getVehicleModelId());
        vo.setSourceDiagramId(diagram.getSourceDiagramId());
        vo.setSplitGroup(diagram.getSplitGroup());
        vo.setCreateTime(diagram.getCreateTime());
        vo.setUpdateTime(diagram.getUpdateTime());

        Long rootId = diagram.getSourceDiagramId();
        if (rootId == null) {
            // 根图：告诉前端它已拆出几张（编辑页据此显示「已拆成 N 张」与折叠入口）
            vo.setSplitCount(countSplitPartsByRoot(projectId).getOrDefault(diagram.getId(), 0));
            return vo;
        }

        CircuitDiagram source = circuitDiagramService.getById(rootId);
        vo.setSourceDiagramName(source == null ? "" : source.getDiagramName());
        // 族内序号：同族按 id 升序（雪花 id 与创建时间同序），源图自己是第 1 张，
        // 所以子图的序号 = 它前面有几张同族图。源图已删除时只剩子图，序号从 1 起算。
        List<CircuitDiagram> family = listFamily(projectId, rootId);
        int index = 1;
        for (CircuitDiagram member : family) {
            if (diagram.getId().equals(member.getId())) {
                break;
            }
            index++;
        }
        vo.setSplitIndex(index);
        vo.setSplitCount(family.size());
        return vo;
    }

    /**
     * 按 {@code projectId} 收口取单张图（三个条件一起判，取不到即 40400，不泄漏别人的图）。
     */
    private CircuitDiagram loadDiagramInProject(Long projectId, Long vehicleModelId, Long diagramId) {
        LambdaQueryWrapper<CircuitDiagram> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitDiagram::getProjectId, projectId)
                .eq(CircuitDiagram::getVehicleModelId, vehicleModelId)
                .eq(CircuitDiagram::getId, diagramId);
        CircuitDiagram diagram = circuitDiagramService.getOne(wrapper);
        if (ObjectUtil.isNull(diagram)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }
        return diagram;
    }

    /**
     * 一族（源图 + 它拆出的全部子图）按 id 升序；只取轻量列，不带 {@code diagram_json}。
     */
    private List<CircuitDiagram> listFamily(Long projectId, Long rootId) {
        LambdaQueryWrapper<CircuitDiagram> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(CircuitDiagram::getId, CircuitDiagram::getSourceDiagramId, CircuitDiagram::getDiagramName)
                .eq(CircuitDiagram::getProjectId, projectId)
                .and(x -> x.eq(CircuitDiagram::getId, rootId).or().eq(CircuitDiagram::getSourceDiagramId, rootId))
                .orderByAsc(CircuitDiagram::getId);
        return circuitDiagramService.list(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteCircuitDiagram(Long projectId, Long vehicleModelId, Long diagramId) {
        log.info("开始删除电路图数据,projectId={},vehicleModelId={},diagramId={}", projectId, vehicleModelId, diagramId);
        ensureProjectBound(projectId, userService.getLoginUser(), "无权删除该项目的电路图");
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.info("删除电路图数据失败,电路图数据不存在,projectId={},vehicleModelId={},diagramId={}", projectId, vehicleModelId, diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }
        // 口径（2026-09-24 定）：删源图**不级联**拆分产物 —— 子图保留、升为根节点显示，
        // 它们的 sourceDiagramId 原样留着（血缘事实不抹）。前端确认框文案「它下面还挂着 N 张
        // 拆分出来的图，删除后它们会变成独立的图」与此一致；要整批撤销走 /split/rollback。
        try {
            LambdaQueryWrapper<CircuitDiagram> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(CircuitDiagram::getProjectId, projectId)
                    .eq(CircuitDiagram::getVehicleModelId, vehicleModelId)
                    .eq(CircuitDiagram::getId, diagramId);
            boolean result = circuitDiagramService.remove(wrapper);
            //删除对应的线束接线数据
            circuitWiresService.removeByDiagramId(circuitDiagram.getId());
            //删除对接关系
            circuitDockingPluginService.removeByDiagramId(circuitDiagram.getId());
            //删除针脚功能
            circuitPinFunctionService.removeByDiagramId(circuitDiagram.getId());
            log.info("删除电路图数据完成,projectId={},vehicleModelId={},diagramId={},result={}", projectId, vehicleModelId, diagramId, result);
            return result;
        } catch (Exception e) {
            log.error("删除电路图数据失败,projectId={},vehicleModelId={},diagramId={}", projectId, vehicleModelId, diagramId, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "删除电路图数据失败");
        }
    }

    @Override
    public Boolean updateCircuitDiagram(Long id, DiagramUpdateRequest request) {
        log.info("开始更新执行电路图数据接口,电路图id={}", id);
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(id);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("更新电路图数据失败,电路图数据不存在,电路图id={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }
        if (CharSequenceUtil.isNotBlank(request.getCircuitDiagramJson())) {
            circuitDiagram.setDiagramJson(request.getCircuitDiagramJson());
        }
        if (request.getVehicleModelId() != null && request.getVehicleModelId() > 0) {
            circuitDiagram.setVehicleModelId(request.getVehicleModelId());
        }
        boolean result = circuitDiagramService.updateById(circuitDiagram);
        log.info("更新电路图数据完成,电路图id={},result={}", id, result);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean uploadCircuitWires(Long diagramId, MultipartFile file, LoginUserVO loginUserVO) {
        log.info("开始上传电路图线束接线数据接口,diagramId={}", diagramId);
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("上传电路图线束接线数据失败,电路图数据不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }

        try (InputStream inputStream = file.getInputStream()) {
            //用 readSheetWithRowNo 读取：把真实 Excel 行号绑到每行，后续校验报「第 N 行」才不会因中间空行而漂
            List<CircuitWireTableHeadDTO> circuitWiresTableList = ExcelUtil.readSheetWithRowNo(inputStream, CIRCUIT_WIRE_TABLE_SHEET_NAME, CircuitWireTableHeadDTO.class, CircuitWireTableHeadDTO::setRowNo);
            //空孔位占位行（线号 / From / To 都是「-」）不构成导线，先归一化占位符再剔除
            circuitWiresTableList.forEach(CircuitWireTableHeadDTO::normalizePlaceholders);
            List<CircuitWireTableHeadDTO> validWireList = circuitWiresTableList.stream()
                    .filter(row -> !row.isIncompleteWire())
                    .toList();
            log.info("上传电路图线束接线数据,解析行数={},有效导线行数={},diagramId={}",
                    circuitWiresTableList.size(), validWireList.size(), diagramId);
            if (CollUtil.isEmpty(validWireList)) {
                log.error("上传电路图线束接线数据失败,没有有效导线,diagramId={}", diagramId);
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "线束接线表中没有有效导线");
            }
            //提取线束接线数据
            List<CircuitWires> wiresList = validWireList.stream()
                    .map(circuitWiresTableHeadDTO ->
                            buildCircuitWires(circuitDiagram, loginUserVO, circuitWiresTableHeadDTO)
                    )
                    .toList();

            // 统计未识别线色（原值 -> 出现次数），用于告警与后续补映射
            Map<String, Long> unmappedStats = new LinkedHashMap<>();
            for (CircuitWires wires : wiresList) {
                if (wires.getWireColorStatus() != null && wires.getWireColorStatus() == WireColorStatus.UNMAPPED.getCode()) {
                    String raw = wires.getWireColor() == null ? "" : wires.getWireColor();
                    unmappedStats.merge(raw, 1L, Long::sum);
                }
            }
            if (unmappedStats.isEmpty()) {
                log.info("上传电路图线束接线数据完成,diagramId={},线色全部识别", diagramId);
            } else {
                long total = unmappedStats.values().stream().mapToLong(Long::longValue).sum();
                String detail = unmappedStats.entrySet().stream()
                        .map(e -> e.getKey() + "(" + e.getValue() + "次)")
                        .collect(Collectors.joining("、"));
                log.warn("上传电路图线束接线数据：本次导入线色未识别 {} 条，涉及 {} 个不同值：{}",
                        total, unmappedStats.size(), detail);
            }

            // 仅覆盖本图的接线数据；针脚定义由独立页面维护，导入不再同步增删。
            circuitWiresService.remove(new LambdaQueryWrapper<CircuitWires>().eq(CircuitWires::getDiagramId, diagramId));

            //保存节点数据
            saveCircuitWiresNodes(circuitDiagram, wiresList);

            //插入线束接线数据
            boolean result = circuitWiresService.saveBatch(wiresList);
            if (BooleanUtil.isFalse(result)) {
                log.error("上传电路图线束接线数据失败,diagramId={}", diagramId);
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "上传电路图线束接线数据失败");
            }

            log.info("上传电路图线束接线数据完成,diagramId={}", diagramId);
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("上传电路图线束接线数据失败,diagramId={}", diagramId, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "上传电路图线束接线数据失败");
        }
    }

    @Override
    public Page<CircuitPinFunctionVO> getCircuitPinFunctionList(Long diagramId, PinFunctionQueryRequest request) {
        log.info("开始执行获取电路图接线功能列表接口,diagramId={}", diagramId);
        //查询电路图信息，回填电路图名称
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("获取电路图接线功能列表失败,电路图数据不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }

        //分页查询接线功能
        Page<CircuitPinFunction> pinFunctionPage = new Page<>(request.getPageNum(), request.getPageSize());
        LambdaQueryWrapper<CircuitPinFunction> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitPinFunction::getDiagramId, diagramId)
                .orderByDesc(CircuitPinFunction::getCreateTime);
        Page<CircuitPinFunction> circuitPinFunctionPage = circuitPinFunctionService.page(pinFunctionPage, wrapper);
        List<CircuitPinFunction> circuitPinFunctionList = circuitPinFunctionPage.getRecords();
        if (CollUtil.isEmpty(circuitPinFunctionList)) {
            log.info("获取电路图接线功能列表完成,无数据,diagramId={}", diagramId);
            return new Page<>();
        }

        //获取创建人信息
        Set<Long> creatorIds = circuitPinFunctionList.stream()
                .map(CircuitPinFunction::getCreatorId)
                .filter(ObjectUtil::isNotNull)
                .collect(Collectors.toSet());
        Map<Long, String> creatorIdRefUsernameMap = CollUtil.isEmpty(creatorIds)
                ? Map.of()
                : userService.listByIds(creatorIds).stream()
                .collect(Collectors.toMap(User::getId, User::getUsername, (x1, x2) -> x1));

        // 组装结果
        List<CircuitPinFunctionVO> result = circuitPinFunctionList.stream().map(circuitPinFunction -> {
            CircuitPinFunctionVO vo = new CircuitPinFunctionVO();
            BeanUtil.copyProperties(circuitPinFunction, vo);
            vo.setDiagramName(circuitDiagram.getDiagramName());
            vo.setCreatorName(creatorIdRefUsernameMap.getOrDefault(circuitPinFunction.getCreatorId(), ""));
            return vo;
        }).toList();

        Page<CircuitPinFunctionVO> resultPage = new Page<>(circuitPinFunctionPage.getCurrent(), circuitPinFunctionPage.getSize());
        resultPage.setRecords(result);
        resultPage.setTotal(circuitPinFunctionPage.getTotal());
        log.info("获取电路图接线功能列表完成,diagramId={},total={}", diagramId, resultPage.getTotal());
        return resultPage;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean uploadCircuitPinFunction(Long diagramId, MultipartFile file, LoginUserVO loginUserVO) {
        log.info("开始执行上传电路图接线功能接口,diagramId={},fileName={}", diagramId, file.getOriginalFilename());
        //校验电路图存在
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("上传电路图接线功能失败,电路图数据不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }

        try {
            //获取「针脚功能」sheet对应的数据（实体 @ExcelProperty 按列下标映射：线束名称/线号/定义）
            List<CircuitPinFunction> sheetData = ExcelUtil.getDataBySheetName(file.getInputStream(), "针脚功能", CircuitPinFunction.class);
            //判断线号为空的行
            int line = 1;
            for (CircuitPinFunction sheetDatum : sheetData) {
                line++;
                if (CharSequenceUtil.isBlank(sheetDatum.getWireNumber())) {
                    log.warn("上传电路图接线功能失败,线号为空,diagramId={},fileName={},line={}", diagramId, file.getOriginalFilename(), line);
                    throw new BusinessException(ErrorCode.PARAMS_ERROR, "第" + line + "行线号为空");
                }
            }
            //组装数据，过滤全空行
            List<CircuitPinFunction> pinFunctions = sheetData.stream()
                    .skip(1)
                    .filter(ObjectUtil::isNotNull)
                    .filter(item -> CharSequenceUtil.isNotBlank(item.getHarnessName())
                            || CharSequenceUtil.isNotBlank(item.getWireNumber())
                            || CharSequenceUtil.isNotBlank(item.getDefinition()))
                    .toList();
            //补充所属电路图与创建人
            pinFunctions.forEach(item -> {
                item.setDiagramId(diagramId);
                item.setCreatorId(loginUserVO.getId());
            });
            if (CollUtil.isEmpty(pinFunctions)) {
                log.warn("上传电路图接线功能失败,文件无有效数据,diagramId={},fileName={}", diagramId, file.getOriginalFilename());
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件中没有有效数据");
            }
            //覆盖语义：先清理该电路图下的旧数据再保存，重复上传不会产生重复记录
            circuitPinFunctionService.lambdaUpdate()
                    .eq(CircuitPinFunction::getDiagramId, diagramId)
                    .remove();
            circuitPinFunctionService.saveBatch(pinFunctions);
            log.info("上传电路图接线功能成功,diagramId={},count={},userId={}", diagramId, pinFunctions.size(), loginUserVO.getId());
            return true;
        } catch (BusinessException e) {
            //业务异常直接抛出，由全局异常处理器返回
            throw e;
        } catch (Exception e) {
            log.error("上传电路图接线功能失败,diagramId={},fileName={}", diagramId, file.getOriginalFilename(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "上传失败，请检查文件格式");
        }
    }

    @Override
    public Page<CircuitDockingPluginVO> getCircuitDockingPluginList(Long diagramId, DockingPluginQueryRequest request) {
        log.info("开始执行获取电路图对插关系列表接口,diagramId={}", diagramId);
        //查询电路图信息，回填电路图名称
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("获取电路图对插关系列表失败,电路图数据不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }

        //分页查询对插关系
        Page<CircuitDockingPlugin> dockingPluginPage = new Page<>(request.getPageNum(), request.getPageSize());
        LambdaQueryWrapper<CircuitDockingPlugin> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitDockingPlugin::getDiagramId, diagramId)
                .orderByDesc(CircuitDockingPlugin::getCreateTime);
        Page<CircuitDockingPlugin> circuitDockingPluginPage = circuitDockingPluginService.page(dockingPluginPage, wrapper);
        List<CircuitDockingPlugin> circuitDockingPluginList = circuitDockingPluginPage.getRecords();
        if (CollUtil.isEmpty(circuitDockingPluginList)) {
            log.info("获取电路图对插关系列表完成,无数据,diagramId={}", diagramId);
            return new Page<>();
        }

        //获取创建人信息
        Set<Long> creatorIds = circuitDockingPluginList.stream()
                .map(CircuitDockingPlugin::getCreatorId)
                .filter(ObjectUtil::isNotNull)
                .collect(Collectors.toSet());
        Map<Long, String> creatorIdRefUsernameMap = CollUtil.isEmpty(creatorIds)
                ? Map.of()
                : userService.listByIds(creatorIds).stream()
                .collect(Collectors.toMap(User::getId, User::getUsername, (x1, x2) -> x1));

        // 组装结果
        List<CircuitDockingPluginVO> result = circuitDockingPluginList.stream().map(circuitDockingPlugin -> {
            CircuitDockingPluginVO vo = new CircuitDockingPluginVO();
            BeanUtil.copyProperties(circuitDockingPlugin, vo);
            vo.setDiagramName(circuitDiagram.getDiagramName());
            vo.setCreator(creatorIdRefUsernameMap.getOrDefault(circuitDockingPlugin.getCreatorId(), ""));
            return vo;
        }).toList();

        Page<CircuitDockingPluginVO> resultPage = new Page<>(circuitDockingPluginPage.getCurrent(), circuitDockingPluginPage.getSize());
        resultPage.setRecords(result);
        resultPage.setTotal(circuitDockingPluginPage.getTotal());
        log.info("获取电路图对插关系列表完成,diagramId={},total={}", diagramId, resultPage.getTotal());
        return resultPage;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean uploadCircuitDockingPlugin(Long diagramId, MultipartFile file, LoginUserVO loginUser) {
        log.info("开始执行上传电路图对插关系接口,diagramId={},fileName={}", diagramId, file.getOriginalFilename());
        //校验电路图存在
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("上传电路图对插关系失败,电路图数据不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }

        try (InputStream input = file.getInputStream()) {
            // EasyExcel 已跳过表头，此处从第一条数据开始处理，不能再次 skip(1)。
            List<CircuitDockingPlugin> sheetData = ExcelUtil.getDataBySheetName(input, CIRCUIT_DOCKING_PLUGIN_TABLE_SHEET_NAME, CircuitDockingPlugin.class);
            List<CircuitDockingPlugin> dockingPlugins = new ArrayList<>();
            //判断插件为空的行
            int line = 1;
            for (CircuitDockingPlugin sheetDatum : sheetData) {
                line++;
                // 连接符是固定辅助字段，仅填写连接符的空白行不构成一条关系。
                if (sheetDatum == null || (CharSequenceUtil.isBlank(sheetDatum.getHarnessNameA())
                        && CharSequenceUtil.isBlank(sheetDatum.getConnectorA())
                        && CharSequenceUtil.isBlank(sheetDatum.getHarnessNameB())
                        && CharSequenceUtil.isBlank(sheetDatum.getConnectorB()))) {
                    continue;
                }
                if (CharSequenceUtil.isBlank(sheetDatum.getConnectorA())) {
                    log.warn("上传电路图对插关系失败,插件A为空,diagramId={},fileName={},line={}", diagramId, file.getOriginalFilename(), line);
                    throw new BusinessException(ErrorCode.PARAMS_ERROR, "第" + line + "行插件A为空");
                }
                if (CharSequenceUtil.isBlank(sheetDatum.getConnectorB())) {
                    log.warn("上传电路图对插关系失败,插件B为空,diagramId={},fileName={},line={}", diagramId, file.getOriginalFilename(), line);
                    throw new BusinessException(ErrorCode.PARAMS_ERROR, "第" + line + "行插件B为空");
                }
                dockingPlugins.add(sheetDatum);
            }
            //补充所属电路图与创建人
            dockingPlugins.forEach(item -> {
                // 后端统一约束，兼容旧 Excel 中缺失或自定义连接符的情况。
                item.setConnectorSymbol(DOCKING_CONNECTOR_SYMBOL);
                item.setProjectId(circuitDiagram.getProjectId());
                item.setVehicleModelId(circuitDiagram.getVehicleModelId());
                item.setDiagramId(diagramId);
                item.setCreatorId(loginUser.getId());
            });
            if (CollUtil.isEmpty(dockingPlugins)) {
                log.warn("上传电路图对插关系失败,文件无有效数据,diagramId={},fileName={}", diagramId, file.getOriginalFilename());
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件中没有有效数据");
            }
            //覆盖语义：先清理该电路图下的旧数据再保存，重复上传不会产生重复记录
            circuitDockingPluginService.remove(new LambdaQueryWrapper<CircuitDockingPlugin>()
                    .eq(CircuitDockingPlugin::getDiagramId, diagramId));
            if (!circuitDockingPluginService.saveBatch(dockingPlugins)) {
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "对插关系导入失败");
            }
            log.info("上传电路图对插关系成功,diagramId={},count={},userId={}", diagramId, dockingPlugins.size(), loginUser.getId());
            return true;
        } catch (BusinessException e) {
            //业务异常直接抛出，由全局异常处理器返回
            throw e;
        } catch (Exception e) {
            log.error("上传电路图对插关系失败,diagramId={},fileName={}", diagramId, file.getOriginalFilename(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "上传失败，请检查文件格式");
        }
    }

    @Override
    public String generateCircuitDiagram(Long diagramId) {
        log.info("开始执行生成电路图接口,diagramId={}", diagramId);
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("生成电路图失败,电路图数据不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }
        String status = circuitDiagram.getStatus();
        CircuitDiagramStatusEnum diagramStatusEnum = CircuitDiagramStatusEnum.getByStatus(status);
        if (ObjectUtil.isNull(diagramStatusEnum)) {
            log.error("生成电路图失败,未知的电路图状态,diagramId={},status={}", diagramId, status);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "未知的电路图状态");
        }
        if (diagramStatusEnum.getStatus().equals(CircuitDiagramStatusEnum.IN_PROGRESS.getStatus())) {
            log.error("生成电路图失败,电路图状态为进行中,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图正在创建中，请稍后再试");
        }
        //更新状态为进行中
        circuitDiagram.setStatus(CircuitDiagramStatusEnum.IN_PROGRESS.getStatus());
        circuitDiagramService.updateById(circuitDiagram);
        //异步生成电路图
        String taskId = IdUtil.fastUUID();
        log.info("开始异步生成电路图,taskId={},diagramId={}", taskId, diagramId);
        circuitAsyncService.generateCircuitDiagram(taskId, diagramId);
        log.info("异步任务创建成功,taskId={},diagramId={}", taskId, diagramId);
        //返回生成任务id
        return taskId;
    }

    // ================================================================== 电路图拆分（M1）

    @Override
    public SplitPlanVO splitPlan(Long diagramId, SplitPlanRequest request) {
        log.info("开始执行拆分规划接口,diagramId={}", diagramId);
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.warn("拆分规划失败,电路图数据不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }
        // 用户须绑定该图所属项目
        ensureProjectBound(circuitDiagram.getProjectId(), userService.getLoginUser());
        if (CharSequenceUtil.isBlank(circuitDiagram.getDiagramJson())) {
            log.warn("拆分规划失败,电路图还没有内容,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "该电路图还没有内容，无法拆分");
        }
        // 策略解析：空按 KEYWORD；未知判为不支持；KEYWORD 必须有规则
        SplitStrategyEnum strategy = resolveStrategy(request);
        if (strategy == SplitStrategyEnum.KEYWORD
                && (request == null || CollUtil.isEmpty(request.getRules()))) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请至少填写一条关键词规则");
        }
        // 只读规划：解析 → 图 → 计划 → 装配（不改源图 JSON 与 status）
        SplitGraphSource source = SplitGraphSource.parse(circuitDiagram.getDiagramJson());
        SplitGraph graph = SplitGraph.of(source);
        // 显式 opt-in（planner=ai 且 strategy=AI_PLAN）才走 AI 计划（§5.4）；
        // 默认配置下 AI_PLAN 已被 resolveStrategy 判为不支持，绝不进入本分支（S5）
        if (strategy == SplitStrategyEnum.AI_PLAN) {
            return splitPlanAiBranch(circuitDiagram, graph);
        }
        SplitPlan plan = resolvePlanner(strategy).plan(graph, request);
        SplitPlanVO vo = SplitPlanAssembler.toVo(plan, graph);
        log.info("拆分规划完成,diagramId={},strategy={},分组数={},总元件数={}",
                diagramId, strategy, vo.getGroups().size(), vo.getTotalNodes());
        return vo;
    }

    // ================================================================== 电路图拆分（M3 · AI 计划层）

    @Override
    public AiSplitPlanVO splitPlanByAi(Long diagramId, AiSplitPlanRequest request) {
        log.info("开始执行AI拆分计划接口,diagramId={}", diagramId);
        // 参数校验（§5.2 错误码表，逐字）
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择要拆分的电路图");
        ThrowUtils.throwIf(ObjectUtil.isNull(request), ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        // 载图 + 归属 + 内容（与 splitPlan 同口径）
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.warn("AI拆分计划失败,电路图数据不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }
        ensureProjectBound(circuitDiagram.getProjectId(), userService.getLoginUser());
        if (CharSequenceUtil.isBlank(circuitDiagram.getDiagramJson())) {
            log.warn("AI拆分计划失败,电路图还没有内容,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "该电路图还没有内容，无法拆分");
        }
        // 确定性基线/回退策略（默认 SEMANTIC；未知 → 40000）
        SplitStrategyEnum baseline = resolveBaselineStrategy(request);
        SplitGraph graph = SplitGraph.of(SplitGraphSource.parse(circuitDiagram.getDiagramJson()));
        SplitPlan deterministicBase = resolvePlanner(baseline).plan(graph, baselineRequest(baseline, request));
        // AI 计划（摘要 → 模型（可配超时）→ 自审 → 展开；无关成败均降级可用）
        AiPlanResult result = aiPlanPlanner.plan(graph, request, null);
        // audit 落库：无论成败都落（S7；失败仅 warn，不阻断计划返回）
        auditAi(circuitDiagram, result);
        // 组装（影子模式默认：groups 仍为确定性结果，AI 计划落 shadowPlan，S4/§5.2）
        boolean degraded = isDegraded(result);
        boolean shadow = shadowMode();
        SplitPlan effective = (shadow || degraded || result.plan() == null) ? deterministicBase : result.plan();
        AiSplitPlanVO vo = toAiVo(SplitPlanAssembler.toVo(effective, graph));
        vo.setDegraded(degraded);
        vo.setDegradeReason(result.degradeReason());
        vo.setUnmatchedSeeds(new ArrayList<>(result.unmatchedSeeds()));
        vo.setExplanation(new ArrayList<>(result.explanation()));
        vo.setProvenance(result.provenance());
        vo.setShadowPlan(shadowPlanOf(shadow, degraded, result, deterministicBase, graph));
        log.info("AI拆分计划完成,diagramId={},baseline={},degraded={},shadow={},分组数={}",
                diagramId, baseline, degraded, shadow, vo.getGroups().size());
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<Long> applySplit(Long projectId, SplitApplyRequest request, LoginUserVO loginUser) {
        log.info("开始执行拆分落库接口,projectId={}", projectId);
        // 步骤 1-4：参数校验（40000）
        ThrowUtils.throwIf(request == null || ObjectUtil.isEmpty(request.getSourceDiagramId()),
                ErrorCode.PARAMS_ERROR, "请选择要拆分的电路图");
        ThrowUtils.throwIf(CollUtil.isEmpty(request.getParts()),
                ErrorCode.PARAMS_ERROR, "请至少保留一张图");
        ThrowUtils.throwIf(request.getParts().size() > MAX_SPLIT_PARTS,
                ErrorCode.PARAMS_ERROR, "一次最多拆成 20 张图");
        for (SplitApplyRequest.SplitPart part : request.getParts()) {
            ThrowUtils.throwIf(part == null || CharSequenceUtil.isBlank(part.getName()),
                    ErrorCode.PARAMS_ERROR, "分区名称不能为空");
        }
        // 步骤 5：源图存在且属于该 projectId（40400）
        LambdaQueryWrapper<CircuitDiagram> sourceWrapper = new LambdaQueryWrapper<>();
        sourceWrapper.eq(CircuitDiagram::getId, request.getSourceDiagramId())
                .eq(CircuitDiagram::getProjectId, projectId);
        CircuitDiagram sourceDiagram = circuitDiagramService.getOne(sourceWrapper);
        if (ObjectUtil.isNull(sourceDiagram)) {
            log.warn("拆分落库失败,电路图数据不存在,projectId={},sourceDiagramId={}",
                    projectId, request.getSourceDiagramId());
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图数据不存在");
        }
        // 步骤 6：用户绑定项目（40300）
        ensureProjectBound(projectId, loginUser);
        // 步骤 7：源图内容（40000）
        if (CharSequenceUtil.isBlank(sourceDiagram.getDiagramJson())) {
            log.warn("拆分落库失败,电路图还没有内容,projectId={},sourceDiagramId={}",
                    projectId, request.getSourceDiagramId());
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "该电路图还没有内容，无法拆分");
        }
        // 按 id 列表重切（跨区端子 / 盒副本 / 坐标平移 全部由后端保证）
        String splitGroup = CharSequenceUtil.isBlank(request.getSplitGroup())
                ? IdUtil.fastUUID() : request.getSplitGroup().trim();
        SplitGraphSource source = SplitGraphSource.parse(sourceDiagram.getDiagramJson());
        List<String> products = circuitGraphCutter.cut(source, request.getParts(), Map.of());
        // 步骤 8：产物闸门（形态 A 走 validate；形态 B 走结构化复解析）
        for (int i = 0; i < products.size(); i++) {
            if (!isProductValid(source, products.get(i))) {
                log.error("拆分落库失败,产物格式错误,projectId={},sourceDiagramId={},index={}",
                        projectId, request.getSourceDiagramId(), i);
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "拆分结果格式错误，已回滚整批操作");
            }
        }
        // 组装新图（与 parts 一一对应）
        List<CircuitDiagram> diagrams = new ArrayList<>();
        for (int i = 0; i < request.getParts().size(); i++) {
            SplitApplyRequest.SplitPart part = request.getParts().get(i);
            CircuitDiagram diagram = new CircuitDiagram();
            diagram.setProjectId(projectId);
            diagram.setVehicleModelId(sourceDiagram.getVehicleModelId());
            diagram.setSourceDiagramId(sourceDiagram.getId());
            diagram.setSplitGroup(splitGroup);
            diagram.setDiagramName(truncateDiagramName(part.getName()));
            diagram.setDiagramJson(products.get(i));
            diagram.setStatus(CircuitDiagramStatusEnum.COMPLETED.getStatus());
            diagram.setCreatedBy(loginUser == null ? null : loginUser.getId());
            diagrams.add(diagram);
        }
        // 单事务落库：任一失败整批不回滚（@Transactional 保障）
        boolean saved;
        try {
            saved = circuitDiagramService.saveBatch(diagrams);
        } catch (Exception e) {
            log.error("拆分落库失败,保存新图异常,projectId={},sourceDiagramId={}",
                    projectId, request.getSourceDiagramId(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "保存拆分结果失败");
        }
        if (!saved) {
            log.error("拆分落库失败,保存新图返回失败,projectId={}", projectId);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "保存拆分结果失败");
        }
        List<Long> newIds = diagrams.stream().map(CircuitDiagram::getId).toList();
        log.info("拆分落库完成,projectId={},sourceDiagramId={},splitGroup={},新图数={}",
                projectId, request.getSourceDiagramId(), splitGroup, newIds.size());
        return newIds;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<Long> rollbackSplit(Long projectId, SplitRollbackRequest request, LoginUserVO loginUser) {
        log.info("开始执行拆分回滚接口,projectId={}", projectId);
        // 步骤 1：批次标识空白（含仅空格）→ 不查库
        String rawSplitGroup = request == null ? null : request.getSplitGroup();
        String splitGroup = rawSplitGroup == null ? null : rawSplitGroup.trim();
        ThrowUtils.throwIf(CharSequenceUtil.isBlank(splitGroup),
                ErrorCode.PARAMS_ERROR, "请指定要回滚的拆分批次");
        // 步骤 2：用户绑定项目（任何查询之前）
        ensureProjectBound(projectId, loginUser);
        // 步骤 3：三重收口查询（projectId + splitGroup + sourceDiagramId 非空）
        LambdaQueryWrapper<CircuitDiagram> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitDiagram::getProjectId, projectId)
                .eq(CircuitDiagram::getSplitGroup, splitGroup)
                .isNotNull(CircuitDiagram::getSourceDiagramId);
        List<CircuitDiagram> batch = circuitDiagramService.list(wrapper);
        if (CollUtil.isEmpty(batch)) {
            log.warn("拆分回滚失败,批次不存在或已回滚,projectId={},splitGroup={}", projectId, splitGroup);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "该拆分批次不存在或已被回滚");
        }
        List<Long> ids = batch.stream().map(CircuitDiagram::getId).toList();
        // 步骤 4：逻辑删除 + 级联清理三表（同 deleteCircuitDiagram 口径）
        try {
            boolean removed = circuitDiagramService.removeByIds(ids);
            if (!removed) {
                log.error("拆分回滚失败,逻辑删除未生效,projectId={},splitGroup={},ids={}", projectId, splitGroup, ids);
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "回滚拆分结果失败");
            }
            for (Long id : ids) {
                circuitWiresService.removeByDiagramId(id);
                circuitDockingPluginService.removeByDiagramId(id);
                circuitPinFunctionService.removeByDiagramId(id);
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("拆分回滚失败,projectId={},splitGroup={}", projectId, splitGroup, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "回滚拆分结果失败");
        }
        log.info("拆分回滚完成,projectId={},splitGroup={},回滚图数={}", projectId, splitGroup, ids.size());
        return ids;
    }

    @Override
    public Boolean deleteCircuitWire(DeleteRequest request) {
        log.info("开始执行删除电路线接口,id={}", request.getId());
        boolean b = circuitWiresService.removeById(request.getId());
        if (!b) {
            log.error("删除电路线失败,id={}", request.getId());
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "删除电路线失败");
        }
        log.info("删除电路线完成,id={}", request.getId());
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean insertCircuitWire(Long diagramId, LoginUserVO loginUser, CircuitWiresInsertRequest request) {
        log.info("开始执行插入电路线接口,diagramId={},userId={}", diagramId, loginUser.getId());
        String wireNo = request.getWireNo();
        String fromNode = request.getFromNode();
        String fromPin = request.getFromPin();
        String toNode = request.getToNode();
        String toPin = request.getToPin();
        if (StrUtil.isBlank(wireNo)) {
            log.error("插入电路线接口,插入电路线失败,线号为空,diagramId={},userId={}", diagramId, loginUser.getId());
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "线号不能为空");
        }
        if (StrUtil.isBlank(fromNode)) {
            log.error("插入电路线接口,插入电路线失败,From节点为空,diagramId={},userId={}", diagramId, loginUser.getId());
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "From节点不能为空");
        }
        if (StrUtil.isBlank(fromPin)) {
            log.error("插入电路线接口,插入电路线失败,From孔位为空,diagramId={},userId={}", diagramId, loginUser.getId());
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "From孔位不能为空");
        }
        if (StrUtil.isBlank(toNode)) {
            log.error("插入电路线接口,插入电路线失败,To节点为空,diagramId={},userId={}", diagramId, loginUser.getId());
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "To节点不能为空");
        }
        if (StrUtil.isBlank(toPin)) {
            log.error("插入电路线接口,插入电路线失败,To孔位为空,diagramId={},userId={}", diagramId, loginUser.getId());
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "To孔位不能为空");
        }

        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("插入电路线接口,插入电路线失败,电路图不存在,diagramId={},userId={}", diagramId, loginUser.getId());
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图不存在");
        }

        CircuitWires circuitWires = circuitWiresService.getByWireNo(circuitDiagram.getProjectId(), circuitDiagram.getVehicleModelId(), wireNo);
        if (ObjectUtil.isNotNull(circuitWires)) {
            log.error("插入电路线接口,插入电路线失败,线号已存在,diagramId={},userId={}", diagramId, loginUser.getId());
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "线号已存在");
        }

        CircuitWires wires = new CircuitWires();
        wires.setProjectId(circuitDiagram.getProjectId());
        wires.setVehicleModelId(circuitDiagram.getVehicleModelId());
        wires.setDiagramId(diagramId);
        wires.setWireNo(wireNo);
        wires.setFromNode(fromNode);
        wires.setFromPin(fromPin);
        wires.setToNode(toNode);
        wires.setToPin(toPin);
        wires.setCreatorId(loginUser.getId());
        wires.setWireColor(request.getWireColor());
        wires.setWireGauge(request.getWireGauge());
        wires.setWireDiameter(request.getWireDiameter());
        wires.setModuleCode(request.getModuleCode());

        CircuitPinFunction circuitPinFunction = new CircuitPinFunction();
        circuitPinFunction.setProjectId(circuitDiagram.getProjectId());
        circuitPinFunction.setVehicleModelId(circuitDiagram.getVehicleModelId());
        circuitPinFunction.setDiagramId(diagramId);
        circuitPinFunction.setWireNumber(wireNo);
        circuitPinFunction.setHarnessName(request.getHarnessName());
        circuitPinFunction.setDefinition(request.getDefinition());
        circuitPinFunction.setCreatorId(loginUser.getId());

        try {
            //保存数据
            circuitWiresService.save(wires);
            circuitPinFunctionService.save(circuitPinFunction);
            return true;
        } catch (Exception e) {
            log.error("插入电路线接口,插入电路线失败,diagramId={},userId={}", diagramId, loginUser.getId(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "插入电路线失败");
        }
    }

    @Override
    public void exportCircuitWire(Long diagramId, HttpServletResponse response) {
        log.info("开始执行导出线束接线表接口,diagramId={}", diagramId);
        //获取电路信息
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("导出线束接线表失败,电路图不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图不存在");
        }
        //获取项目信息
        Project project = projectService.getById(circuitDiagram.getProjectId());
        //获取车辆信息
        VehicleModel vehicleModel = vehicleModelService.getById(circuitDiagram.getVehicleModelId());

        //根据电路图id获取线束接线数据
        List<CircuitWires> circuitWiresList = circuitWiresService.getByDiagramId(diagramId);
        if (CollUtil.isEmpty(circuitWiresList)) {
            log.warn("导出线束接线表接口，线束接线数据为空,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "线束接线数据为空");
        }

        try {
            // 兼容本图的历史导出信息；新导入不再生成旧针脚功能记录，导出允许缺省。
            List<CircuitPinFunction> circuitPinFunctionList = circuitPinFunctionService.getByDiagramId(diagramId);
            Map<String, CircuitPinFunction> circuitPinFunctionMap = circuitPinFunctionList.stream()
                    .collect(Collectors.toMap(CircuitPinFunction::getWireNumber, Function.identity(), (first, next) -> first));

            //构造表数据
            List<CircuitWireTableHeadDTO> circuitWireTableHeadDTOList = new ArrayList<>();
            int number = 1;
            for (CircuitWires circuitWires : circuitWiresList) {
                CircuitWireTableHeadDTO circuitWireTableHeadDTO = new CircuitWireTableHeadDTO();
                CircuitPinFunction circuitPinFunction = circuitPinFunctionMap.get(circuitWires.getWireNo());
                circuitWireTableHeadDTO.setNumber(number++);
                circuitWireTableHeadDTO.setWireNo(circuitWires.getWireNo());
                circuitWireTableHeadDTO.setFromNode(circuitWires.getFromNode());
                circuitWireTableHeadDTO.setFromPin(circuitWires.getFromPin());
                circuitWireTableHeadDTO.setToNode(circuitWires.getToNode());
                circuitWireTableHeadDTO.setToPin(circuitWires.getToPin());
                circuitWireTableHeadDTO.setColor(circuitWires.getWireColor());
                circuitWireTableHeadDTO.setWireGauge(circuitWires.getWireGauge());
                circuitWireTableHeadDTO.setWireDiameter(circuitWires.getWireDiameter());
                circuitWireTableHeadDTO.setModuleCode(circuitWires.getModuleCode());
                circuitWireTableHeadDTO.setCreateTime(circuitWires.getCreateTime());
                circuitWireTableHeadDTO.setUpdateTime(circuitWires.getUpdateTime());
                if (circuitPinFunction != null) {
                    circuitWireTableHeadDTO.setDefinition(circuitPinFunction.getDefinition());
                    circuitWireTableHeadDTO.setWireName(circuitPinFunction.getHarnessName());
                }
                circuitWireTableHeadDTOList.add(circuitWireTableHeadDTO);
            }
            log.info("导出线束接线表接口，构造线束接线数据完成,diagramId={},size={}", diagramId, circuitWireTableHeadDTOList.size());

            String fileName = String.format("%s-%s-%s-线束接线表.xlsx", project.getName(), vehicleModel.getModelName(), circuitDiagram.getDiagramName());
            // 导出数据
            ExcelUtil.exportToResponse(response, fileName, CircuitWireTableHeadDTO.class, CIRCUIT_WIRE_TABLE_SHEET_NAME, circuitWireTableHeadDTOList);
            log.info("导出线束接线表接口，导出线束接线数据完成,diagramId={},size={}", diagramId, circuitWireTableHeadDTOList.size());
        } catch (Exception e) {
            log.error("导出线束接线表接口，导出线束接线数据失败,diagramId={}", diagramId, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "导出线束接线表失败");
        }
    }

    @Override
    public void exportCircuitDockingPlugin(Long diagramId, HttpServletResponse response) {
        log.info("开始执行导出对插关系接口,diagramId={}", diagramId);
        //获取电路信息
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("导出对插关系失败,电路图不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图不存在");
        }

        try {
            //获取项目信息
            Project project = projectService.getById(circuitDiagram.getProjectId());
            //获取车辆信息
            VehicleModel vehicleModel = vehicleModelService.getById(circuitDiagram.getVehicleModelId());

            //获取对插关系数据
            List<CircuitDockingPlugin> circuitDockingPluginList = circuitDockingPluginService.getByDiagramId(diagramId);
            if (CollUtil.isEmpty(circuitDockingPluginList)) {
                log.warn("导出对插关系接口，对插关系数据为空,diagramId={}", diagramId);
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "对插关系数据为空");
            }

            log.info("导出对插关系接口，获取到对插关系数据,size={},diagramId={}", circuitDockingPluginList.size(), diagramId);
            String fileName = String.format("%s-%s-%s-对插关系.xlsx", project.getName(), vehicleModel.getModelName(), circuitDiagram.getDiagramName());
            ExcelUtil.exportToResponse(response, fileName, CircuitDockingPlugin.class, CIRCUIT_DOCKING_PLUGIN_TABLE_SHEET_NAME, circuitDockingPluginList);
            log.info("导出对插关系接口，导出对插关系数据完成,diagramId={},size={}", diagramId, circuitDockingPluginList.size());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("导出对插关系接口，导出对插关系数据失败,diagramId={}", diagramId, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "导出对插关系失败");
        }
    }

    @Override
    public Boolean updateCircuitDockingPlugin(Long diagramId, DockingPluginUpdateRequest request) {
        log.info("开始执行更新对插关系接口,diagramId={}, dockingPluginId={}", diagramId, request.getId());
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("更新对插关系失败,电路图不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图不存在");
        }

        CircuitDockingPlugin dockingPlugin = circuitDockingPluginService.getById(request.getId());
        if (ObjectUtil.isNull(dockingPlugin)) {
            log.error("更新对插关系失败,对插关系不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "对插关系不存在");
        }

        dockingPlugin.setHarnessNameA(request.getHarnessNameA());
        dockingPlugin.setConnectorA(request.getConnectorA());
        dockingPlugin.setConnectorSymbol(DOCKING_CONNECTOR_SYMBOL);
        dockingPlugin.setHarnessNameB(request.getHarnessNameB());
        dockingPlugin.setConnectorB(request.getConnectorB());
        dockingPlugin.setProjectId(circuitDiagram.getProjectId());
        dockingPlugin.setVehicleModelId(circuitDiagram.getVehicleModelId());
        boolean result = circuitDockingPluginService.updateById(dockingPlugin);
        if (!result) {
            log.error("更新对插关系接口，更新对插关系数据失败,diagramId={},dockingPluginId={}", diagramId, dockingPlugin.getId());
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "更新对插关系失败");
        }
        log.info("更新对插关系接口，更新对插关系数据成功,diagramId={},dockingPluginId={}", diagramId, dockingPlugin.getId());
        return true;

    }

    @Override
    public Boolean saveCircuitDockingPlugin(Long diagramId, DockingPluginSaveRequest request, LoginUserVO loginUser) {
        log.info("开始执行保存对插关系接口,diagramId={},request={}", diagramId, request);
        CircuitDiagram circuitDiagram = circuitDiagramService.getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("保存对插关系失败,电路图不存在,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图不存在");
        }

        CircuitDockingPlugin circuitDockingPlugin = new CircuitDockingPlugin();
        circuitDockingPlugin.setHarnessNameA(request.getHarnessNameA());
        circuitDockingPlugin.setConnectorA(request.getConnectorA());
        circuitDockingPlugin.setConnectorSymbol(DOCKING_CONNECTOR_SYMBOL);
        circuitDockingPlugin.setHarnessNameB(request.getHarnessNameB());
        circuitDockingPlugin.setConnectorB(request.getConnectorB());
        circuitDockingPlugin.setProjectId(circuitDiagram.getProjectId());
        circuitDockingPlugin.setVehicleModelId(circuitDiagram.getVehicleModelId());
        circuitDockingPlugin.setDiagramId(diagramId);
        circuitDockingPlugin.setCreatorId(loginUser.getId());
        boolean result = circuitDockingPluginService.save(circuitDockingPlugin);
        if (!result) {
            log.error("保存对插关系接口，保存对插关系数据失败,diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "保存对插关系失败");
        }

        log.info("保存对插关系接口，保存对插关系数据成功,diagramId={},dockingPluginId={}", diagramId, circuitDockingPlugin.getId());
        return true;
    }

    @Override
    public Boolean deleteCircuitDockingPlugin(DeleteRequest request) {
        log.info("开始执行删除对插关系接口,id={}", request.getId());
        CircuitDockingPlugin dockingPlugin = circuitDockingPluginService.getById(request.getId());
        if (ObjectUtil.isNull(dockingPlugin)) {
            log.error("删除对插关系失败,对插关系不存在,id={}", request.getId());
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "对插关系不存在");
        }
        boolean result = circuitDockingPluginService.removeById(request.getId());
        if (!result) {
            log.error("删除对插关系接口，删除对插关系数据失败,id={}", request.getId());
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "删除对插关系失败");
        }
        log.info("删除对插关系接口，删除对插关系数据成功,id={}", request.getId());
        return true;
    }

    @Override
    public List<WireImportIssueVO> validCircuitWires(Long projectId, Long vehicleModelId, MultipartFile file) {
        log.info("开始执行验证电路图连接关系接口,projectId={},vehicleModelId={},fileName={}", projectId, vehicleModelId, file.getOriginalFilename());

        try (InputStream inputStream = file.getInputStream()) {
            //读取文件数据
            List<CircuitWireTableHeadDTO> inputCircuitWireList = ExcelUtil.readSheetWithRowNo(
                    inputStream,
                    CIRCUIT_WIRE_TABLE_SHEET_NAME,
                    CircuitWireTableHeadDTO.class,
                    CircuitWireTableHeadDTO::setRowNo
            );
            //空孔位占位行不构成导线：不剔除会把「线号为 -」判成重复、把 To=- 判成节点不存在
            inputCircuitWireList.forEach(CircuitWireTableHeadDTO::normalizePlaceholders);
            inputCircuitWireList = inputCircuitWireList.stream()
                    .filter(row -> !row.isIncompleteWire())
                    .toList();
            if (CollUtil.isEmpty(inputCircuitWireList)) {
                log.error("验证电路图连接关系失败,输入数据为空,projectId={},vehicleModelId={}", projectId, vehicleModelId);
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "输入数据为空");
            }
            //获取历史导入数据判断当前输入的连接关系是否正确
            List<CircuitWires> circuitWiresList = circuitWiresService.getByProjectIdAndVehicleModelId(projectId, vehicleModelId);

            //检测线号是否重复
            List<WireImportIssueVO> repeatWireNoList = validWireNoRepeat(projectId, vehicleModelId, inputCircuitWireList);
            //清单数据是否有对应的数据
            List<WireImportIssueVO> invalidApplianceList = validAppliance(projectId, vehicleModelId, inputCircuitWireList);
            //校验导线颜色是否已配置
            List<WireImportIssueVO> invalidWireColorList = validWireColor(inputCircuitWireList, vehicleModelId);
            //校验连接关系是否正确
            List<WireImportIssueVO> invalidConnectionList = validConnection(inputCircuitWireList, circuitWiresList);
            //判断针脚数是否超过清单定义的数量
            List<WireImportIssueVO> invalidPinCountList = validPinCount(projectId, vehicleModelId, inputCircuitWireList);
            List<WireImportIssueVO> missingPinDefinitions = validPinDefinitions(projectId, vehicleModelId, inputCircuitWireList);


            List<WireImportIssueVO> wireImportIssueVOList = new ArrayList<>();
            wireImportIssueVOList.addAll(repeatWireNoList);
            wireImportIssueVOList.addAll(invalidApplianceList);
            wireImportIssueVOList.addAll(invalidWireColorList);
            wireImportIssueVOList.addAll(invalidConnectionList);
            wireImportIssueVOList.addAll(invalidPinCountList);
            wireImportIssueVOList.addAll(missingPinDefinitions);

            log.info("验证电路图连接关系接口，验证电路图连接关系数据完成,projectId={},vehicleModelId={},size={}", projectId, vehicleModelId, wireImportIssueVOList.size());
            return wireImportIssueVOList;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("验证电路图连接关系接口，验证电路图连接关系数据失败,projectId={},vehicleModelId={}", projectId, vehicleModelId, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "验证电路图连接关系失败");
        }
    }

    private List<WireImportIssueVO> validPinDefinitions(Long projectId, Long vehicleModelId,
                                                       List<CircuitWireTableHeadDTO> rows) {
        Set<String> nodeCodes = rows.stream()
                .flatMap(row -> Stream.of(row.getFromNode(), row.getToNode()))
                .map(node -> node.strip().toUpperCase(Locale.ROOT))
                .filter(node -> !node.startsWith("SP_"))
                .collect(Collectors.toSet());
        if (nodeCodes.isEmpty()) {
            return List.of();
        }
        // 一次读取本批节点的有效定义，跨页重复记录按节点和完整孔位去重。
        List<CircuitNodePinFunction> saved = nodePinFunctionMapper.selectList(
                new LambdaQueryWrapper<CircuitNodePinFunction>()
                        .eq(CircuitNodePinFunction::getProjectId, projectId)
                        .eq(CircuitNodePinFunction::getVehicleModelId, vehicleModelId)
                        .in(CircuitNodePinFunction::getNodeCode, nodeCodes)
                        .eq(CircuitNodePinFunction::getStatus, "已找到"));
        Set<NodePinKey> available = saved.stream()
                .filter(pin -> StrUtil.isNotBlank(pin.getNodeCode())
                        && StrUtil.isNotBlank(pin.getPinNumber()) && StrUtil.isNotBlank(pin.getDefinition()))
                .map(pin -> new NodePinKey(pin.getNodeCode(), pin.getPinNumber()))
                .collect(Collectors.toSet());
        List<WireImportIssueVO> issues = new ArrayList<>();
        for (CircuitWireTableHeadDTO row : rows) {
            addMissingPinDefinition(row, row.getFromNode(), row.getFromPin(), "孔位1(From)", available, issues);
            addMissingPinDefinition(row, row.getToNode(), row.getToPin(), "孔位2(To)", available, issues);
        }
        return issues;
    }

    private void addMissingPinDefinition(CircuitWireTableHeadDTO row, String nodeCode, String pinNumber,
                                          String column, Set<NodePinKey> available, List<WireImportIssueVO> issues) {
        NodePinKey key = new NodePinKey(nodeCode, pinNumber);
        // 绞接点沿用现有校验规则，功能定义检查应用到器件和连接器的实际针脚。
        if (key.nodeCode().startsWith("SP_") || available.contains(key)) {
            return;
        }
        issues.add(WireImportIssueVO.builder()
                .rowNo(row.getRowNo())
                .number(row.getNumber())
                .column(column)
                .code(WIRE_PIN_DEFINITION_NOT_FOUND)
                .message(WIRE_PIN_DEFINITION_NOT_FOUND.getMsg())
                .value(nodeCode + " / " + pinNumber)
                .relatedRows(List.of())
                .build());
    }

    private List<WireImportIssueVO> validPinCount(Long projectId, Long vehicleModelId, List<CircuitWireTableHeadDTO> inputCircuitWireList) {
        log.info("开始验证电路图针脚数是否超过清单定义数量");
        List<ApplianceListItem> applianceListItemList = applianceListItemService.getByProjectIdAndVehicleModelId(projectId, vehicleModelId);
        if (CollUtil.isEmpty(applianceListItemList)) {
            log.error("验证电路图针脚数是否超过清单定义数量失败,电器清单为空,projectId={},vehicleModelId={}", projectId, vehicleModelId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电器清单为空,请先配置电器清单");
        }
        Map<String, String> applianceListItemMap = applianceListItemList.stream()
                .collect(Collectors.toMap(ApplianceListItem::getDrawingNo, ApplianceListItem::getPinCount));

        List<WireImportIssueVO> wireImportIssueVOList = new ArrayList<>();
        for (CircuitWireTableHeadDTO circuitWireTableHeadDTO : inputCircuitWireList) {
            String fromNode = circuitWireTableHeadDTO.getFromNode();
            String toNode = circuitWireTableHeadDTO.getToNode();
            String fromNodePinCount = applianceListItemMap.get(fromNode);
            String toNodePinCount = applianceListItemMap.get(toNode);

            //未找到对应针脚数量
            if (!fromNode.startsWith("SP_") && StrUtil.isBlank(fromNodePinCount)) {
                WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                        .rowNo(circuitWireTableHeadDTO.getRowNo())
                        .number(circuitWireTableHeadDTO.getNumber())
                        .column("From")
                        .code(WIRE_PIN_COUNT_NOT_FOUND)
                        .message(WIRE_PIN_COUNT_NOT_FOUND.getMsg())
                        .value(fromNode)
                        .relatedRows(List.of())
                        .build();
                wireImportIssueVOList.add(wireImportIssueVO);
                continue;
            }
            if (!toNode.startsWith("SP_") && StrUtil.isBlank(toNodePinCount)) {
                WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                        .rowNo(circuitWireTableHeadDTO.getRowNo())
                        .number(circuitWireTableHeadDTO.getNumber())
                        .column("To")
                        .code(WIRE_PIN_COUNT_NOT_FOUND)
                        .message(WIRE_PIN_COUNT_NOT_FOUND.getMsg())
                        .value(toNode)
                        .relatedRows(List.of())
                        .build();
                wireImportIssueVOList.add(wireImportIssueVO);
                continue;
            }

            if (ObjectUtil.isNull(fromNodePinCount) || ObjectUtil.isNull(toNodePinCount)) {
                if (!fromNode.startsWith("SP_") && !toNode.startsWith("SP_")){
                    WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                            .rowNo(circuitWireTableHeadDTO.getRowNo())
                            .number(circuitWireTableHeadDTO.getNumber())
                            .column("From/To")
                            .code(WIRE_PIN_COUNT_NOT_FOUND)
                            .message(WIRE_PIN_COUNT_NOT_FOUND.getMsg())
                            .value(fromNode + "/" + toNode)
                            .relatedRows(List.of())
                            .build();
                    wireImportIssueVOList.add(wireImportIssueVO);
                }
            }

            //针脚编号从一开始依次递增，当编号大于清单定义的针脚数量时，说明针脚数超出清单定义数量
            if (!fromNode.startsWith("SP_") && isPinNumberExceeded(circuitWireTableHeadDTO.getFromPin(), fromNodePinCount)) {
                WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                        .number(circuitWireTableHeadDTO.getNumber())
                        .rowNo(circuitWireTableHeadDTO.getRowNo())
                        .column("孔位1(From)")
                        .code(WIRE_PIN_COUNT_EXCEEDED)
                        .message(WIRE_PIN_COUNT_EXCEEDED.getMsg())
                        .value(circuitWireTableHeadDTO.getFromPin() + "/" + fromNodePinCount)
                        .relatedRows(List.of())
                        .build();
                wireImportIssueVOList.add(wireImportIssueVO);
            }

            if (!toNode.startsWith("SP_") && isPinNumberExceeded(circuitWireTableHeadDTO.getToPin(), toNodePinCount)) {
                WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                        .number(circuitWireTableHeadDTO.getNumber())
                        .rowNo(circuitWireTableHeadDTO.getRowNo())
                        .column("孔位2(To)")
                        .code(WIRE_PIN_COUNT_EXCEEDED)
                        .message(WIRE_PIN_COUNT_EXCEEDED.getMsg())
                        .value(circuitWireTableHeadDTO.getToPin() + "/" + toNodePinCount)
                        .relatedRows(List.of())
                        .build();
                wireImportIssueVOList.add(wireImportIssueVO);
            }
        }
        if (CollUtil.isNotEmpty(wireImportIssueVOList)) {
            log.warn("电路图针脚数存在错误，请确认针脚数是否正确,size={}", wireImportIssueVOList.size());
        }

        log.info("验证电路图针脚数是否超过清单定义数量完成,size={}", wireImportIssueVOList.size());
        return wireImportIssueVOList;
    }

    private boolean isPinNumberExceeded(String pinNumber, String pinCount) {
        // 字母及组合孔位通过完整编号匹配定义，纯数字孔位继续校验数量上限。
        return pinNumber.matches("[0-9]+") && pinCount.matches("[0-9]+")
                && new BigInteger(pinNumber).compareTo(new BigInteger(pinCount)) > 0;
    }

    private List<WireImportIssueVO> validConnection(List<CircuitWireTableHeadDTO> inputCircuitWireList, List<CircuitWires> circuitWiresList) {
        log.info("开始验证电路图接线是否正确");
        //构建历史数据连接关系
        List<CircuitConnection> circuitConnections = circuitWiresList.stream().map(circuitWires -> {
            CircuitConnection circuitConnection = new CircuitConnection();
            circuitConnection.setFromNode(circuitWires.getFromNode());
            circuitConnection.setFromPin(circuitWires.getFromPin());
            circuitConnection.setToNode(circuitWires.getToNode());
            circuitConnection.setToPin(circuitWires.getToPin());
            return circuitConnection;
        }).toList();

        //没有历史数据跳过检测
        if (CollUtil.isEmpty(circuitConnections)) {
            log.info("验证电路图接线是否正确，没有历史数据，跳过检测");
            return Collections.emptyList();
        }

        List<WireImportIssueVO> wireImportIssueVOList = new ArrayList<>();
        for (CircuitWireTableHeadDTO circuitWireTableHeadDTO : inputCircuitWireList) {
            CircuitConnection inputCircuitConnection = new CircuitConnection();
            inputCircuitConnection.setFromNode(circuitWireTableHeadDTO.getFromNode());
            inputCircuitConnection.setFromPin(circuitWireTableHeadDTO.getFromPin());
            inputCircuitConnection.setToNode(circuitWireTableHeadDTO.getToNode());
            inputCircuitConnection.setToPin(circuitWireTableHeadDTO.getToPin());
            if (!circuitConnections.contains(inputCircuitConnection)) {
                WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                        .rowNo(circuitWireTableHeadDTO.getRowNo())
                        .number(circuitWireTableHeadDTO.getNumber())
                        .column("From/To")
                        .code(WIRE_CONNECTION_NOT_FOUND)
                        .message(WIRE_CONNECTION_NOT_FOUND.getMsg())
                        .value(inputCircuitConnection.toString())
                        .relatedRows(List.of())
                        .build();
                wireImportIssueVOList.add(wireImportIssueVO);
            }
        }
        if (CollUtil.isNotEmpty(wireImportIssueVOList)) {
            log.warn("电路图接线存在错误，请确认接线关系是否正确,size={}", wireImportIssueVOList.size());
        }

        log.info("验证电路图接线是否正确完成,size={}", wireImportIssueVOList.size());
        return wireImportIssueVOList;
    }

    private List<WireImportIssueVO> validWireColor(List<CircuitWireTableHeadDTO> inputCircuitWireList, Long vehicleModelId) {
        log.info("开始验证电路图导线颜色是否输入正确");
        //获取当前车型生效的颜色配置（车型行 + 通用模板）
        List<DictWireColor> dictWireColorList = dictWireColorService.listBase(Boolean.TRUE, vehicleModelId);
        if (CollUtil.isEmpty(dictWireColorList)) {
            log.error("验证电路图导线颜色是否输入正确失败,系统颜色配置为空");
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "系统颜色配置为空,请先配置系统颜色");
        }
        List<String> colorCodeList = dictWireColorList.stream().map(DictWireColor::getColorCode).toList();

        List<WireImportIssueVO> invalidWireColorList = new ArrayList<>();
        for (CircuitWireTableHeadDTO circuitWireTableHeadDTO : inputCircuitWireList) {
            String color = circuitWireTableHeadDTO.getColor();
            String[] colors = color.split("/");
            for (String c : colors) {
                if (!colorCodeList.contains(c.toLowerCase())) {
                    WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                            .rowNo(circuitWireTableHeadDTO.getRowNo())
                            .number(circuitWireTableHeadDTO.getNumber())
                            .column("颜色")
                            .code(WIRE_COLOR_NOT_FOUND)
                            .message(WIRE_COLOR_NOT_FOUND.getMsg())
                            .value(color)
                            .relatedRows(List.of())
                            .build();
                    invalidWireColorList.add(wireImportIssueVO);
                }
            }
        }
        if (CollUtil.isNotEmpty(invalidWireColorList)) {
            log.warn("电路图导线颜色存在错误,请确认导线颜色是否正确,size={}", invalidWireColorList.size());
        }
        log.info("验证电路图导线颜色是否输入正确完成,size={}", invalidWireColorList.size());
        return invalidWireColorList;
    }

    private List<WireImportIssueVO> validAppliance(Long projectId, Long vehicleModelId, List<CircuitWireTableHeadDTO> inputCircuitWireList) {
        log.info("开始判断节点是否存在清单中");
        //查询清单
        List<ApplianceListItem> applianceListItems = applianceListItemService.getByProjectIdAndVehicleModelId(projectId, vehicleModelId);
        if (CollUtil.isEmpty(applianceListItems)) {
            log.error("验证电路图节点是否存在清单中失败,电器清单为空,projectId={},vehicleModelId={}", projectId, vehicleModelId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电器清单为空,请先配置电器清单");
        }
        List<String> drawingNoList = applianceListItems.stream().map(ApplianceListItem::getDrawingNo).toList();

        List<WireImportIssueVO> invalidApplianceList = new ArrayList<>();
        //判断输入的连接关系节点是否在清单中存在
        for (CircuitWireTableHeadDTO circuitWireTableHeadDTO : inputCircuitWireList) {
            String fromNode = circuitWireTableHeadDTO.getFromNode();
            String toNode = circuitWireTableHeadDTO.getToNode();
            //跳过绞接点
            if (!fromNode.startsWith("SP_") && !drawingNoList.contains(fromNode)) {
                WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                        .rowNo(circuitWireTableHeadDTO.getRowNo())
                        .number(circuitWireTableHeadDTO.getNumber())
                        .column("From")
                        .code(APPLIANCE_NOT_FOUND)
                        .message(APPLIANCE_NOT_FOUND.getMsg())
                        .value(fromNode)
                        .relatedRows(List.of())
                        .build();
                invalidApplianceList.add(wireImportIssueVO);
            }
            if (!toNode.startsWith("SP_") && !drawingNoList.contains(toNode)) {
                WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                        .rowNo(circuitWireTableHeadDTO.getRowNo())
                        .number(circuitWireTableHeadDTO.getNumber())
                        .column("To")
                        .code(APPLIANCE_NOT_FOUND)
                        .message(APPLIANCE_NOT_FOUND.getMsg())
                        .value(toNode)
                        .relatedRows(List.of())
                        .build();
                invalidApplianceList.add(wireImportIssueVO);
            }
        }
        if (CollUtil.isNotEmpty(invalidApplianceList)) {
            log.warn("电路图节点存在错误,请确认节点编号是否正确,size={}", invalidApplianceList.size());
        }

        log.info("验证电路图节点是否存在清单中完成,size={}", invalidApplianceList.size());
        return invalidApplianceList;
    }

    private List<WireImportIssueVO> validWireNoRepeat(Long projectId, Long vehicleModelId, List<CircuitWireTableHeadDTO> circuitWireTableHeadDTOList) {
        log.info("开始验证电路图线号是否重复");
        //提取线号
        HashSet<String> set = new HashSet<>();
        List<WireImportIssueVO> repeatWireNoList = new ArrayList<>();

        for (CircuitWireTableHeadDTO circuitWireTableHeadDTO : circuitWireTableHeadDTOList) {
            if (!set.add(circuitWireTableHeadDTO.getWireNo())) {
                //将重复的线号添加到列表中
                WireImportIssueVO wireImportIssueVO = WireImportIssueVO.builder()
                        .rowNo(circuitWireTableHeadDTO.getRowNo())
                        .number(circuitWireTableHeadDTO.getNumber())
                        .column("线号")
                        .code(WIRE_NO_DUPLICATED)
                        .message(WIRE_NO_DUPLICATED.getMsg())
                        .value(circuitWireTableHeadDTO.getWireNo())
                        .relatedRows(List.of())
                        .build();
                repeatWireNoList.add(wireImportIssueVO);
            }
        }
        if (CollUtil.isNotEmpty(repeatWireNoList)) {
            log.warn("电路图线号存在重复,size={}", repeatWireNoList.size());
        }

        log.info("验证电路图线号是否重复完成,size={}", repeatWireNoList.size());
        return repeatWireNoList;
    }
// ------------------------------------------------------------------ 拆分内部工具

    /**
     * 策略解析：空按 {@code KEYWORD}（接口文档 §3.1 缺省）；未知 / M2/M3 预留值判为不支持。
     *
     * <p><b>M3 边界（S5）</b>：{@code AI_PLAN} 仅在 {@code circuit.split.planner=ai}（显式 opt-in）
     * 时才放行；默认 {@code deterministic} 下仍判 {@code 40000 不支持的拆分策略}（保持 M2 行为）。
     */
    private SplitStrategyEnum resolveStrategy(SplitPlanRequest request) {
        String raw = request == null ? null : request.getStrategy();
        if (raw == null || raw.isBlank()) {
            return SplitStrategyEnum.KEYWORD;
        }
        SplitStrategyEnum strategy = SplitStrategyEnum.normalize(raw);
        boolean allowed = strategy != null && (SUPPORTED_SPLIT_STRATEGIES.contains(strategy)
                || (strategy == SplitStrategyEnum.AI_PLAN && aiEnabled()));
        if (!allowed) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "不支持的拆分策略");
        }
        return strategy;
    }

    /**
     * {@code /ai} 端点确定性基线/回退策略解析：空按 {@code SEMANTIC}；未知 / {@code AI_PLAN} 本身判不支持。
     */
    private SplitStrategyEnum resolveBaselineStrategy(AiSplitPlanRequest request) {
        String raw = request == null ? null : request.getStrategy();
        if (raw == null || raw.isBlank()) {
            return SplitStrategyEnum.SEMANTIC;
        }
        SplitStrategyEnum strategy = SplitStrategyEnum.normalize(raw);
        if (strategy == null || !SUPPORTED_SPLIT_STRATEGIES.contains(strategy)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "不支持的拆分策略");
        }
        return strategy;
    }

    /**
     * 基线请求：把 {@code /ai} 请求的基线策略/语义键转成确定性 planner 能消费的 {@code SplitPlanRequest}。
     */
    private static SplitPlanRequest baselineRequest(SplitStrategyEnum baseline, AiSplitPlanRequest request) {
        SplitPlanRequest baselineRequest = new SplitPlanRequest();
        baselineRequest.setStrategy(baseline.name());
        baselineRequest.setSemanticStrategy(request == null ? null : request.getSemanticStrategy());
        return baselineRequest;
    }

    /**
     * 主 {@code plan} 的显式 AI 分支（仅 {@code planner=ai} + {@code strategy=AI_PLAN} 可达，§5.4）。
     *
     * <p>影子模式 → {@code groups}=确定性结果、附 {@code provenance(planner=ai)}；非影子 → {@code groups}=AI 计划；
     * AI 降级 → 确定性结果。返回形态是 {@code SplitPlanVO}（无 {@code shadowPlan} 字段）。
     */
    private SplitPlanVO splitPlanAiBranch(CircuitDiagram circuitDiagram, SplitGraph graph) {
        AiSplitPlanRequest aiRequest = new AiSplitPlanRequest();
        aiRequest.setStrategy(SplitStrategyEnum.SEMANTIC.name());
        AiPlanResult result = aiPlanPlanner.plan(graph, aiRequest, null);
        auditAi(circuitDiagram, result);
        boolean degraded = isDegraded(result);
        boolean shadow = shadowMode();
        SplitPlan deterministic = semanticPlanner.plan(graph, new SplitPlanRequest());
        SplitPlan effective = (shadow || degraded || result.plan() == null) ? deterministic : result.plan();
        SplitPlanVO vo = SplitPlanAssembler.toVo(effective, graph);
        vo.setDegraded(degraded);
        vo.setDegradeReason(result.degradeReason());
        vo.setUnmatchedSeeds(new ArrayList<>(result.unmatchedSeeds()));
        vo.setProvenance(result.provenance());
        return vo;
    }

    /**
     * 影子对比计划：AI 降级 → {@code null}；影子模式 → AI 计划；非影子 → 确定性计划（§5.2）。
     */
    private static SplitPlanVO shadowPlanOf(boolean shadow, boolean degraded, AiPlanResult result,
                                            SplitPlan deterministicBase, SplitGraph graph) {
        if (degraded) {
            return null;
        }
        if (shadow) {
            return result.plan() == null ? null : SplitPlanAssembler.toVo(result.plan(), graph);
        }
        return SplitPlanAssembler.toVo(deterministicBase, graph);
    }

    /**
     * AI 计划降级判定：编排自报降级 或 最后一次闸门未过。
     */
    private static boolean isDegraded(AiPlanResult result) {
        return result.degraded() || result.lastGateReport() == null || !result.lastGateReport().valid();
    }

    /**
     * 是否显式启用 AI 计划器（{@code circuit.split.planner=ai}）；空配置（单测）按未启用处理。
     */
    private boolean aiEnabled() {
        return splitProperties != null && splitProperties.isAiPlanner();
    }

    /**
     * 影子模式（默认 {@code true}）；空配置（单测）按默认处理。
     */
    private boolean shadowMode() {
        return splitProperties == null || splitProperties.getAi() == null
                || splitProperties.getAi().isShadowMode();
    }

    /**
     * AI 计划审计落库（S7）：{@code strategy=ai}、{@code digestHash/model} 取自 provenance（不含密钥）。
     * 审计失败只 warn，不阻断计划返回。
     */
    private void auditAi(CircuitDiagram circuitDiagram, AiPlanResult result) {
        if (circuitSplitPlanAuditService == null || circuitDiagram == null) {
            return;
        }
        Long operatorId = null;
        try {
            LoginUserVO loginUser = userService.getLoginUser();
            operatorId = loginUser == null ? null : loginUser.getId();
        } catch (Exception e) {
            log.warn("AI计划审计获取登录用户失败,operatorId 置空:{}", e.getMessage());
        }
        try {
            circuitSplitPlanAuditService.record(result, circuitDiagram.getProjectId(),
                    circuitDiagram.getId(), operatorId);
        } catch (Exception e) {
            log.warn("AI计划审计落库失败,diagramId={}:{}", circuitDiagram.getId(), e.getMessage());
        }
    }

    /**
     * {@code SplitPlanVO} → {@code AiSplitPlanVO}（平铺复制，§5.2/§5.2.1）。
     */
    private static AiSplitPlanVO toAiVo(SplitPlanVO base) {
        AiSplitPlanVO vo = new AiSplitPlanVO();
        vo.setGroups(base.getGroups());
        vo.setConflicts(base.getConflicts());
        vo.setContainerConflicts(base.getContainerConflicts());
        vo.setUnmatchedKeywords(base.getUnmatchedKeywords());
        vo.setTotalNodes(base.getTotalNodes());
        vo.setDroppedEdges(base.getDroppedEdges());
        vo.setDroppedEdgeCount(base.getDroppedEdgeCount());
        return vo;
    }

    /**
     * 按策略分派 L1 计划器（新增策略只需在此加一行映射，不动 L0/L2）。
     */
    private SplitPlanner resolvePlanner(SplitStrategyEnum strategy) {
        return switch (strategy) {
            case KEYWORD -> tracePlanner;
            case SEMANTIC -> semanticPlanner;
            case POWER_RAIL -> powerRailPlanner;
            case CONTAINER -> containerPlanner;
            case FUNCTION -> functionPlanner;
            default -> throw new BusinessException(ErrorCode.PARAMS_ERROR, "不支持的拆分策略");
        };
    }

    /**
     * 产物闸门（§5.3 第 8 步）。
     *
     * <p><b>形态 A</b>（{@code nodes}/{@code edges}）走 {@link CircuitGraphJsonValidatorTool#validate}；
     * <b>形态 B</b>（{@code cells}）不能走 validate（其 rule 1 只认 {@code nodes}/{@code edges} 非空），
     * 改走「{@code JSONUtil.isTypeJSON} + {@code SplitGraphSource.parse} 成功」的结构化复解析校验。
     *
     * @param source      源图（判定形态）
     * @param productJson 切图产物
     * @return 合法返回 true
     */
    private boolean isProductValid(SplitGraphSource source, String productJson) {
        if (CharSequenceUtil.isBlank(productJson)) {
            return false;
        }
        if (source.isCellsForm()) {
            if (!JSONUtil.isTypeJSON(productJson)) {
                return false;
            }
            try {
                SplitGraphSource.parse(productJson);
                return true;
            } catch (BusinessException e) {
                return false;
            }
        }
        return circuitGraphJsonValidatorTool.validate(productJson).valid();
    }

    /**
     * 分区名落库：超过 {@value #DIAGRAM_NAME_MAX_LENGTH} 字符截断并打 warn（不报错）。
     */
    private String truncateDiagramName(String name) {
        if (name != null && name.length() > DIAGRAM_NAME_MAX_LENGTH) {
            log.warn("分区名超长被截断,原长度={},上限={}", name.length(), DIAGRAM_NAME_MAX_LENGTH);
            return name.substring(0, DIAGRAM_NAME_MAX_LENGTH);
        }
        return name;
    }

    /**
     * 项目归属校验：当前用户须绑定 {@code projectId}（查 {@code sys_user_project}）。
     *
     * @param projectId 项目ID
     * @param loginUser 登录用户
     * @throws BusinessException 未登录用户或未绑定 → {@code 40300 无权在该项目下创建电路图}
     */
    private void ensureProjectBound(Long projectId, LoginUserVO loginUser) {
        ensureProjectBound(projectId, loginUser, "无权在该项目下创建电路图");
    }

    /**
     * 项目归属收口：当前用户必须绑定该 {@code projectId}（{@code sys_user_project}）。
     *
     * <p>读 / 删 / 拆分共用这一处判定，只是提示文案不同 —— 血缘查询按 {@code sourceDiagramId}
     * 拉子图时也必须走它，否则换个项目 id 就能读到别人族的图。
     */
    private void ensureProjectBound(Long projectId, LoginUserVO loginUser, String deniedMessage) {
        if (loginUser == null || ObjectUtil.isEmpty(loginUser.getId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ERROR, deniedMessage);
        }

        if (loginUser.getRoleCode().equals(RoleConstant.ROLE_SYSTEM_ADMIN)) {
            return;
        }

        LambdaQueryWrapper<UserProject> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(UserProject::getUserId, loginUser.getId())
                .eq(UserProject::getProjectId, projectId);
        List<UserProject> bindings = userProjectMapper.selectList(wrapper);
        if (CollUtil.isEmpty(bindings)) {
            log.warn("用户未绑定项目,userId={},projectId={}", loginUser.getId(), projectId);
            throw new BusinessException(ErrorCode.FORBIDDEN_ERROR, deniedMessage);
        }
    }

    private CircuitWires buildCircuitWires(CircuitDiagram circuitDiagram, LoginUserVO loginUserVO, CircuitWireTableHeadDTO circuitWiresTableHeadDTO) {
        CircuitWires circuitWires = new CircuitWires();
        circuitWires.setProjectId(circuitDiagram.getProjectId());
        circuitWires.setVehicleModelId(circuitDiagram.getVehicleModelId());
        circuitWires.setFromNode(circuitWiresTableHeadDTO.getFromNode());
        circuitWires.setFromPin(circuitWiresTableHeadDTO.getFromPin());
        circuitWires.setToNode(circuitWiresTableHeadDTO.getToNode());
        circuitWires.setToPin(circuitWiresTableHeadDTO.getToPin());
        circuitWires.setModuleCode(circuitWiresTableHeadDTO.getModuleCode());
        circuitWires.setWireNo(circuitWiresTableHeadDTO.getWireNo());
        circuitWires.setWireDiameter(circuitWiresTableHeadDTO.getWireDiameter());
        circuitWires.setDiagramId(circuitDiagram.getId());
        circuitWires.setCreatorId(loginUserVO.getId());
        circuitWires.setWireColor(circuitWiresTableHeadDTO.getColor());
        circuitWires.setWireGauge(circuitWiresTableHeadDTO.getWireGauge());
        // 导入期即解析线色并落状态：未识别放行（保业务连续性），但状态可见可补
        WireColorParseResult colorResult = wireColorResolver.resolve(
                circuitWiresTableHeadDTO.getColor(), circuitDiagram.getVehicleModelId());
        circuitWires.setWireColorCode(colorResult.getCode());
        circuitWires.setWireColorStatus(colorResult.getStatus() == null ? null : colorResult.getStatus().getCode());
        return circuitWires;
    }

    /**
     * 保存节点
     *
     * @param circuitDiagram 电路图
     * @param wiresList      线列表
     */
    private void saveCircuitWiresNodes(CircuitDiagram circuitDiagram, List<CircuitWires> wiresList) {
        List<String> nodeList = new ArrayList<>();
        List<String> fromNodeList = wiresList.stream().map(CircuitWires::getFromNode).distinct().toList();
        List<String> toNodeList = wiresList.stream().map(CircuitWires::getToNode).distinct().toList();
        nodeList.addAll(fromNodeList);
        nodeList.addAll(toNodeList);

        List<CircuitNodes> circuitNodesList = nodeList.stream().distinct().map(node -> {
            CircuitNodes circuitNodes = new CircuitNodes();
            circuitNodes.setNodeName(node);
            circuitNodes.setProjectId(circuitDiagram.getProjectId());
            circuitNodes.setVehicleModelId(circuitDiagram.getVehicleModelId());
            return circuitNodes;
        }).toList();
        circuitNodesService.saveBatch(circuitNodesList);
    }
}
