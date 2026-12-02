package com.forcartech.service.circuit.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.ai.tools.CircuitGraphJsonValidatorTool;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.manager.SseEmitterManager;
import com.forcartech.mapper.circuit.ApplianceListItemMapper;
import com.forcartech.model.dto.circuit.NodePinKey;
import com.forcartech.model.dto.graph.CircuitEdge;
import com.forcartech.model.dto.graph.CircuitVertex;
import com.forcartech.model.dto.graph.LineAttribute;
import com.forcartech.model.entity.*;
import com.forcartech.model.enums.CircuitDiagramStatusEnum;
import com.forcartech.model.enums.CircuitNodeTypeEnum;
import com.forcartech.model.dto.graph.relationship.CircuitGraph;
import com.forcartech.model.dto.graph.x6.ValidationReport;
import com.forcartech.model.enums.SseMessageTypeEnum;
import com.forcartech.model.vo.circuit.EdgeInfoVO;
import com.forcartech.service.circuit.*;
import com.forcartech.common.core.layout.LayoutScorer;
import com.forcartech.common.core.layout.SelfReviewLoop;
import com.forcartech.common.core.layout.VisualLayoutAdvisor;
import com.forcartech.common.core.layout.engine.CircuitLayoutEngine;
import com.forcartech.common.core.layout.engine.LayoutMetrics;
import com.forcartech.mapper.circuit.CircuitWiresMapper;
import com.forcartech.service.file.FileMetadataService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jgrapht.alg.connectivity.ConnectivityInspector;
import org.jgrapht.graph.DefaultUndirectedGraph;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.forcartech.model.enums.CircuitNodeTypeEnum.*;
import static com.forcartech.common.constant.CircuitConstant.DOCKING_CONNECTOR_SYMBOL;

/**
 * @author damin
 * @description 针对表【circuit_wires(线缆连接表)】的数据库操作Service实现
 * @createDate 2026-07-28 11:52:58
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CircuitWiresServiceImpl extends ServiceImpl<CircuitWiresMapper, CircuitWires>
        implements CircuitWiresService {
    private final FileMetadataService fileMetadataService;
    private final CircuitWiresMapper circuitWiresMapper;
    private final ApplianceListItemMapper applianceListItemMapper;
    private final CircuitDockingPluginService circuitDockingPluginService;
    private final NodePinDefinitionResolver nodePinDefinitionResolver;
    private final SseEmitterManager emitterManager;
    private final CircuitDiagramService circuitDiagramService;
    private final TransactionTemplate transactionTemplate;
    private final AiGenerateService aiGenerateService;
    /**
     * X6 JSON 代码闸门（与 repair agent 共用同一份实现）
     */
    private final CircuitGraphJsonValidatorTool circuitGraphJsonValidator;
    /**
     * 排版评分器，作为自审补丁的采纳闸门
     */
    private final LayoutScorer layoutScorer;
    /**
     * 修复 agent：挂着 ModelCallLimitHook，未挂 SkillsAgentHook，专做最小改动
     */
    private final ReactAgent circuitRepairReactAgent;
    /**
     * 视觉排版顾问：截图后与参考图对比，产出 rule=8 的排版建议
     */
    private final VisualLayoutAdvisor visualLayoutAdvisor;
    /**
     * 确定性布局引擎：本地算坐标与样式，不依赖模型
     */
    private final CircuitLayoutEngine circuitLayoutEngine;

    /**
     * 坐标归属开关。
     *
     * <p>{@code true}（默认）：坐标与导线样式全部由 {@link CircuitLayoutEngine} 本地确定性计算，
     * 关键路径 <b>0 次 LLM 调用</b> —— 模型超时、限流、输出围栏、格式跑偏都不再影响出图。
     * <p>{@code false}：走原「AI 生成 + 自审闭环」路径，代码完整保留在
     * {@link #renderByAi(String, Long, CircuitGraph)} 中。
     * <p>切换只需改配置，无需改代码：
     * <pre>{@code circuit.layout.deterministic: false}</pre>
     */
    @Value("${circuit.layout.deterministic:true}")
    private boolean deterministicLayout;

    @Override
    public CircuitGraph generateConnectionRelationship(Long projectId, Long vehicleModelId, Long fileMetadataId) {
        log.info("开始获取电路图连接关系,projectId={},vehicleModelId={},fileMetadataId={}", projectId, vehicleModelId, fileMetadataId);
        FileMetadata fileMetadata = fileMetadataService.getById(fileMetadataId);
        if (ObjectUtil.isNull(fileMetadata)) {
            log.error("获取图连接关系失败,文件元数据不存在,projectId={},vehicleModelId={},fileMetadataId={}", projectId, vehicleModelId, fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "数据不存在");
        }
        //获取电器清单数据
        List<ApplianceListItem> applianceListItems = getCircuitApplianceListItems(projectId, vehicleModelId);
        if (CollUtil.isEmpty(applianceListItems)) {
            log.error("获取图连接关系失败,电器清单为空,projectId={},vehicleModelId={},fileMetadataId={}", projectId, vehicleModelId, fileMetadataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电器清单不存在请先检查数据清单是否已配置");
        }

        try {
            //获取连接关系数据
            List<CircuitWires> circuitWiresList = getByDiagramId(fileMetadataId);

            //获取对接插件对应关系 nodeNo -> 对接插件的ApplianceListItem
            Map<String, ApplianceListItem> dockingPluginMap = getDockingPlugin(projectId, vehicleModelId, circuitWiresList, applianceListItems);
            log.info("获取对接插件对应关系完成,dockingPluginMap={}", dockingPluginMap);

            //创建连接关系
            log.info("开始创建连接关系,projectId={},vehicleModelId={},fileMetadataId={}", projectId, vehicleModelId, fileMetadataId);
            DefaultUndirectedGraph<CircuitVertex, CircuitEdge> graph = createConnection(fileMetadata.getFileId(), circuitWiresList, dockingPluginMap);

            log.info("创建连接关系完成,开始返回详细的连接关系,projectId={},vehicleModelId={},fileMetadataId={}", projectId, vehicleModelId, fileMetadataId);
            return getConnectionDetail(fileMetadata.getId(), graph, applianceListItems, projectId, vehicleModelId);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("获取电路图连接关系失败,projectId={},vehicleModelId={},fileMetadataId={}", projectId, vehicleModelId, fileMetadataId, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }
    }

    @Override
    public List<CircuitWires> getByDiagramId(Long diagramId) {
        if (diagramId == null || diagramId <= 0) {
            return List.of();
        }
        LambdaQueryWrapper<CircuitWires> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitWires::getDiagramId, diagramId);
        return list(wrapper);
    }

    @Override
    public List<CircuitWires> getDockingPluginConnection(Long fileId, Set<String> nodeNoList, Set<String> pinList) {
        List<CircuitWires> dockingPluginFromConnection = circuitWiresMapper.getDockingPluginFromConnection(fileId, nodeNoList, pinList);
        List<CircuitWires> dockingPluginToConnection = circuitWiresMapper.getDockingPluginToConnection(fileId, nodeNoList, pinList);
        return dockingPluginFromConnection.addAll(dockingPluginToConnection) ? dockingPluginFromConnection : new ArrayList<>(dockingPluginFromConnection);
    }

    private List<ApplianceListItem> getCircuitApplianceListItems(Long projectId, Long vehicleModelId) {
        LambdaQueryWrapper<ApplianceListItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ApplianceListItem::getProjectId, projectId)
                .eq(ApplianceListItem::getVehicleModelId, vehicleModelId);
        return applianceListItemMapper.selectList(wrapper);
    }

    @Override
    public Map<String, ApplianceListItem> getDockingPlugin(Long projectId, Long vehicleModelId, List<CircuitWires> circuitWiresList, Collection<ApplianceListItem> applianceListItems) throws Exception {
        Set<String> drawingNoList = new HashSet<>();

        // 获取所有涉及的图纸编号
        for (CircuitWires circuitWires : circuitWiresList) {
            String from = circuitWires.getFromNode();
            String to = circuitWires.getToNode();
            drawingNoList.add(from);
            drawingNoList.add(to);
        }

        return getDockingRelationshipMap(projectId, vehicleModelId, drawingNoList, applianceListItems);
    }

    @Override
    public boolean removeByDiagramId(Long diagramId) {
        if (diagramId == null || diagramId <= 0) {
            return false;
        }
        LambdaQueryWrapper<CircuitWires> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitWires::getDiagramId, diagramId);
        return remove(wrapper);
    }

    @Override
    public void generateGraph(String taskId, CircuitDiagram circuitDiagram) {
        Long diagramId = circuitDiagram.getId();
        //根据电路图id获取连接信息
        List<CircuitWires> circuitWiresList = getByDiagramId(diagramId);
        if (CollUtil.isEmpty(circuitWiresList)) {
            log.error("生成电路图连接关系失败,连接信息为空,diagramId={}", diagramId);
            markGenerateFailed(taskId, diagramId, "线束接线数据不存在");
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "线束接线数据不存在");
        }

        //获取电器清单数据
        List<ApplianceListItem> applianceListItems = getCircuitApplianceListItems(circuitDiagram.getProjectId(), circuitDiagram.getVehicleModelId());
        if (CollUtil.isEmpty(applianceListItems)) {
            log.error("生成电路图连接关系失败,电器清单为空,diagramId={}", diagramId);
            markGenerateFailed(taskId, diagramId, "电器清单不存在请先检查数据清单是否已配置");
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电器清单不存在请先检查数据清单是否已配置");
        }
        //电器清单数据转换为Map
        Map<String, ApplianceListItem> applianceListItemMap = applianceListItems.stream().collect(Collectors.toMap(ApplianceListItem::getDrawingNo, Function.identity()));

        try {
            // 在连接器节点转换前，以接线表的原始图纸编号和孔位查询两端功能。
            Map<NodePinKey, String> definitions = nodePinDefinitionResolver.resolve(
                    circuitDiagram.getProjectId(), circuitDiagram.getVehicleModelId(), circuitWiresList.stream()
                            .flatMap(wire -> Stream.of(new NodePinKey(wire.getFromNode(), wire.getFromPin()),
                                    new NodePinKey(wire.getToNode(), wire.getToPin()))).toList());
            //创建连接关系
            DefaultUndirectedGraph<CircuitVertex, CircuitEdge> graph = getConnRelationship(diagramId, circuitWiresList, applianceListItemMap, definitions);

            CircuitGraph circuitGraph = setGraphAttribute(circuitDiagram, graph, applianceListItemMap);

            sendSseMessage(taskId, SseMessageTypeEnum.GENERATE_CIRCUIT_AGENT_RESULT, Map.of("message", "生成电路图连接关系完成"));

            log.info("开始生成电路图,taskId={},diagramId={},deterministicLayout={}",
                    taskId, diagramId, deterministicLayout);
            // 坐标只有一处真值源：确定性布局开启时不再调用模型，AI 路径完整保留在 renderByAi
            // 再次生成时读回上一次画布 JSON 里的 manualSizes（用户手拖过的尺寸），让这些节点保留其尺寸
            String saveJson = deterministicLayout
                    ? renderByLayoutEngine(taskId, diagramId, circuitGraph,
                    parseManualSizes(circuitDiagram.getDiagramJson()))
                    : renderByAi(taskId, diagramId, circuitGraph);
            transactionTemplate.executeWithoutResult(status -> {
                boolean b = circuitDiagramService.saveGraphResult(diagramId, saveJson);
                if (!b) {
                    log.error("保存电路图连接关系失败,diagramId={}", diagramId);
                    throw new BusinessException(ErrorCode.SYSTEM_ERROR, "保存电路图连接关系失败");
                }
                //更新电路图状态为完成
                circuitDiagramService.updateStatus(diagramId, CircuitDiagramStatusEnum.COMPLETED.getStatus());
            });

            //发送完成事件
            sendSseMessage(taskId, SseMessageTypeEnum.GENERATE_CIRCUIT_AGENT_COMPLETE, Map.of("message", "生成电路图完成"));
            emitterManager.complete(taskId);
            log.info("生成电路图完成,taskId={},diagramId={}", taskId, diagramId);
        } catch (BusinessException e) {
            // 生成过程中的业务异常统一收尾，确保失败任务可以再次发起。
            markGenerateFailed(taskId, diagramId, e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("生成电路图连接关系失败,diagramId={}", diagramId, e);
            //更新电路图状态为失败
            markGenerateFailed(taskId, diagramId, "生成电路图连接关系失败");
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "操作失败");
        }
    }

    /**
     * 确定性布局路径：坐标与导线样式全部本地计算，<b>不调用任何 LLM</b>。
     *
     * <p>仍然走与 AI 路径<b>同一套</b> {@link CircuitGraphJsonValidatorTool 代码闸门}：
     * 产物必须自洽才允许落库，避免"换个算法就把不可用结果写进库"。
     *
     * @return 可直接落库的 X6 JSON
     */
    private String renderByLayoutEngine(String taskId, Long diagramId, CircuitGraph circuitGraph,
                                        Map<String, double[]> manualSizes) {
        long start = System.currentTimeMillis();
        CircuitLayoutEngine.LayoutOptions options = CircuitLayoutEngine.LayoutOptions.DEFAULT;
        CircuitLayoutEngine.LayoutResult layout =
                circuitLayoutEngine.layoutWithReport(circuitGraph, manualSizes, options);
        LayoutMetrics metrics = LayoutMetrics.of(layout.graph());

        // v2 排版守门：三条硬约束（不重叠 / 坐标全落栅格 / 启用正交折点时无斜线段）只要被破坏，
        // 就说明栅格量化或正交路由出了问题。此时退回保守选项（关闭正交折点与目标搜索，
        // 仅保留栅格量化与尺寸联动间距），宁可退化成改动前的观感，也不能出「坏图」。
        // 注意：对角线只有在产出折点时才有意义——保守模式下前端自己走 orth 路由，
        // 度量口径退化为「两端直连」，此时不参与硬约束判定。
        if (!hardInvariantsHold(metrics, options)) {
            log.warn("确定性布局未满足 v2 硬约束,回退保守布局,diagramId={},指标={}", diagramId, metrics.summary());
            options = CircuitLayoutEngine.LayoutOptions.CONSERVATIVE;
            layout = circuitLayoutEngine.layoutWithReport(circuitGraph, manualSizes, options);
            metrics = LayoutMetrics.of(layout.graph());
            log.info("保守布局指标,diagramId={},指标={}", diagramId, metrics.summary());
        }

        // 观测量：layoutPenalty 越小越好。刻意与 AI 路径的 0~100 分（LayoutScorer#score）分开口径，
        // 只做记录与回归对比，不参与既有的自审采纳逻辑。
        log.info("确定性布局质量,diagramId={},penalty={},正交折点={},指标={}",
                diagramId, layoutScorer.layoutPenalty(layout.graph()), options.orthogonalVertices(),
                metrics.summary());

        String json = circuitGraphJsonValidator.codec().toJson(layout.graph());

        ValidationReport report = circuitGraphJsonValidator.validate(json);
        if (!report.valid()) {
            log.error("确定性布局产物未通过自检,diagramId={},errors={}", diagramId, report.errors());
            throw new BusinessException(ErrorCode.SYSTEM_ERROR,
                    "生成电路图失败，布局自检未通过（" + report.errors().size() + " 项）");
        }
        log.info("确定性布局完成,diagramId={},nodes={},edges={},告警数={},耗时={}ms",
                diagramId, layout.graph().nodes().size(), layout.graph().edges().size(),
                layout.input().warnings().size(), System.currentTimeMillis() - start);
        return json;
    }

    @Override
    public CircuitWires getByWireNo(Long projectId, Long vehicleModelId, String wireNo) {
        LambdaQueryWrapper<CircuitWires> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(CircuitWires::getProjectId, projectId);
        queryWrapper.eq(CircuitWires::getVehicleModelId, vehicleModelId);
        queryWrapper.eq(CircuitWires::getWireNo, wireNo);
        return circuitWiresMapper.selectOne(queryWrapper);
    }

    @Override
    public List<CircuitWires> getByProjectIdAndVehicleModelId(Long projectId, Long vehicleModelId) {
        LambdaQueryWrapper<CircuitWires> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(CircuitWires::getProjectId, projectId);
        queryWrapper.eq(CircuitWires::getVehicleModelId, vehicleModelId);
        return circuitWiresMapper.selectList(queryWrapper);
    }

    /**
     * v2 排版硬约束校验：节点不重叠、坐标 100% 落在栅格上、启用正交折点时不允许出现斜线段。
     *
     * <p>这三条是可读性的底线（重叠=图形压盖、非栅格=排列参差、斜线=非正交走线）；
     * 交叉数、折弯数、紧凑度等属于优化目标，只记录不拦截。
     */
    private static boolean hardInvariantsHold(LayoutMetrics metrics,
                                              CircuitLayoutEngine.LayoutOptions options) {
        return metrics.overlapPairs() == 0
                && metrics.gridSnapRate() >= 1.0 - 1e-9
                && (!options.orthogonalVertices() || metrics.diagonalSegments() == 0);
    }

    /**
     * 从上次保存的画布 JSON 中解析「用户手拖的尺寸覆盖表」({@code manualSizes})。
     *
     * <p>前端在画布 JSON 的<b>顶层</b>写入 {@code manualSizes}（与 {@code layout} 同级），
     * 形如 {@code {"layout":"deterministic","cells":[...],"manualSizes":{"D6900":[608,104]}}}，
     * 键是 X6 节点 id，值是 {@code [width, height]}。再次生成时读回这张表，
     * 让被用户拖动手调过尺寸的节点保留其尺寸（引擎算出的只是初值）。
     *
     * <p><b>防御式解析</b>：JSON 为空 / 缺 {@code manualSizes} / 值非对象 / 条目不是二元数组 /
     * 含非有限或 {@code ≤0} 的数字，全部<b>静默跳过</b>——一条坏条目不能让整次生成失败。
     * 解析采纳数与跳过数记 info 日志，便于排查「为什么某个节点没被覆盖」。
     *
     * @param diagramJson 上次生成的画布 JSON（可能为 null / 空串）
     * @return 节点 id → {@code [width, height]}；无任何有效覆盖时返回空表（非 null）
     */
    public static Map<String, double[]> parseManualSizes(String diagramJson) {
        Map<String, double[]> overrides = new LinkedHashMap<>();
        if (CharSequenceUtil.isBlank(diagramJson)) {
            return overrides;
        }
        try {
            JSONObject root = JSONUtil.parseObj(diagramJson);
            Object raw = root.get("manualSizes");
            if (!(raw instanceof JSONObject sizes)) {
                // 缺字段或值不是对象：视为无覆盖
                return overrides;
            }
            int parsed = 0;
            int skipped = 0;
            for (Map.Entry<String, Object> entry : sizes.entrySet()) {
                double[] size = parseSize(entry.getValue());
                if (size == null) {
                    skipped++;
                    continue;
                }
                overrides.put(entry.getKey(), size);
                parsed++;
            }
            if (parsed > 0 || skipped > 0) {
                log.info("解析 manualSizes: 采纳={}, 跳过={}", parsed, skipped);
            }
        } catch (Exception e) {
            // 整段 JSON 解析失败也不阻断生成，只是本轮不应用任何手拖尺寸
            log.warn("解析 manualSizes 失败, 跳过全部覆盖: {}", e.getMessage());
        }
        return overrides;
    }

    /**
     * 解析单个手拖尺寸条目。
     *
     * @return {@code [width, height]}（已校验为有限正数）；非法返回 null
     */
    private static double[] parseSize(Object value) {
        if (!(value instanceof JSONArray arr) || arr.size() != 2) {
            return null;
        }
        Object w = arr.get(0);
        Object h = arr.get(1);
        if (!(w instanceof Number nw) || !(h instanceof Number nh)) {
            return null;
        }
        double width = nw.doubleValue();
        double height = nh.doubleValue();
        if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0 || height <= 0) {
            return null;
        }
        return new double[]{width, height};
    }

    /**
     * 原 AI 生成路径：模型出图 → 自审自修（阶段一结构修复 + 阶段二排版优化）→ 代码闸门。
     *
     * <p>切换到确定性布局（{@code circuit.layout.deterministic: true}）后本方法不再被调用，
     * 但完整保留以便随时回退 —— 这是有意的：切流只改配置，不改代码。
     *
     * @return 可直接落库的规范化 X6 JSON
     */
    private String renderByAi(String taskId, Long diagramId, CircuitGraph circuitGraph) {
        String jsonStr = JSONUtil.toJsonStr(circuitGraph);
        String result = aiGenerateService.renderingCircuitJson(jsonStr);

        //自审自修：阶段一结构修复（errors 严格递减才采纳）+ 阶段二排版优化（分数严格递增才采纳）
        //阶段二由 visualLayoutAdvisor 截图并与参考图对比，把排版差异转成 rule=8 建议注入修复提示词
        SelfReviewLoop selfReviewLoop = new SelfReviewLoop(
                circuitGraphJsonValidator, layoutScorer, circuitGraphJsonValidator.codec(),
                visualLayoutAdvisor);
        SelfReviewLoop.Result verdict = selfReviewLoop.run(
                result,
                (currentJson, report) -> repairCircuitJson(
                        SelfReviewLoop.buildRepairPrompt(currentJson, report)),
                new SelfReviewLoop.Config(SelfReviewLoop.DEFAULT_MAX_ROUNDS,
                        SelfReviewLoop.DEFAULT_MAX_NO_IMPROVE, true));

        //代码闸门：必须通过全部规则校验才允许落库
        if (!verdict.valid() || CharSequenceUtil.isBlank(verdict.json())) {
            log.error("生成电路图失败,自检未通过,diagramId={},stopReason={},score={},errors={}",
                    diagramId, verdict.stopReason(), verdict.score(), verdict.errors());
            throw new BusinessException(ErrorCode.SYSTEM_ERROR,
                    "生成电路图失败，自检未通过（" + verdict.errors().size() + " 项）");
        }
        log.info("电路图自检通过,diagramId={},score={},rounds={},adopted={},stopReason={}",
                diagramId, verdict.score(), verdict.rounds(), verdict.adopted(), verdict.stopReason());
        if (verdict.graph() != null) {
            log.info("电路图排版明细,diagramId={},detail={}", diagramId, layoutScorer.detail(verdict.graph()));
        }
        //使用规范化后的 JSON，而非模型原文，避免落库带围栏/寒暄的脏文本
        return verdict.json();
    }

    /**
     * 自审修复调用。
     *
     * <p>走 {@code circuitRepairReactAgent}（仅挂 ModelCallLimitHook + 校验工具，无 SkillsAgentHook），
     * 由 {@link SelfReviewLoop} 传入错误清单做最小改动修复。
     *
     * <p>失败一律返回空串：循环会将其判为「候选不可解析 → noImprove++」并熔断退出，
     * 而不是把异常炸穿主流程。
     *
     * @param repairPrompt 已拼装好的修复提示词
     * @return 修复后的 X6 JSON；失败返回空串
     */
    private String repairCircuitJson(String repairPrompt) {
        if (CharSequenceUtil.isBlank(repairPrompt)) {
            return "";
        }
        try {
            AssistantMessage message = circuitRepairReactAgent.call(new UserMessage(repairPrompt));
            String text = message == null ? null : message.getText();
            if (CharSequenceUtil.isBlank(text)) {
                log.warn("自审修复结果为空");
                return "";
            }
            log.info("自审修复完成,size={}", text.length());
            return text;
        } catch (Exception e) {
            log.warn("自审修复调用失败，本轮放弃", e);
            return "";
        }
    }

    private CircuitGraph setGraphAttribute(CircuitDiagram circuitDiagram, DefaultUndirectedGraph<CircuitVertex, CircuitEdge> graph, Map<String, ApplianceListItem> applianceListItemMap) {
        ConnectivityInspector<CircuitVertex, CircuitEdge> inspector =
                new ConnectivityInspector<>(graph);
        List<Set<CircuitVertex>> components = inspector.connectedSets();

        // 全图口径的「每节点接出针脚数」：判定 component / partial_component 必须用它
        Map<String, Long> pinsByNode = countPinsByNode(graph);

        CircuitGraph result = new CircuitGraph();
        result.setVehicleModelId(circuitDiagram.getVehicleModelId());
        List<CircuitGraph.CircuitNode> nodes = new ArrayList<>();
        List<CircuitGraph.CircuitWires> wires = new ArrayList<>();
        for (Set<CircuitVertex> component : components) {

            // 从原图中找出这些顶点之间的所有边
            Set<CircuitEdge> edges = graph.edgeSet().stream()
                    .filter(e -> component.contains(graph.getEdgeSource(e))
                            && component.contains(graph.getEdgeTarget(e)))
                    .collect(Collectors.toSet());

            List<CircuitGraph.CircuitNode> nodeInfoList = getNodeInfoList(component, applianceListItemMap, pinsByNode);
            nodes.addAll(nodeInfoList);

            List<CircuitGraph.CircuitWires> circuitWires = edges.stream().map(edge -> {
                //边的起始点
                CircuitVertex sourceVertex = graph.getEdgeSource(edge);
                //边的终点
                CircuitVertex targetVertex = graph.getEdgeTarget(edge);
                LineAttribute lineAttribute = edge.getLineAttribute();
                CircuitGraph.PinDTO sourcePin = CircuitGraph.PinDTO.builder()
                        .nodeNo(sourceVertex.getNodeNo())
                        .pin(sourceVertex.getPin())
                        .pinNo(sourceVertex.getPinNo())
                        .definition(edge.getSourceDefinition())
                        .build();
                CircuitGraph.PinDTO targetPin = CircuitGraph.PinDTO.builder()
                        .nodeNo(targetVertex.getNodeNo())
                        .pin(targetVertex.getPin())
                        .pinNo(targetVertex.getPinNo())
                        .definition(edge.getTargetDefinition())
                        .build();
                return CircuitGraph.CircuitWires.builder()
                        .source(sourcePin)
                        .target(targetPin)
                        .lineAttribute(lineAttribute)
                        .build();
            }).toList();
            wires.addAll(circuitWires);
        }
        result.setNodes(nodes);
        result.setWires(wires);
        return result;
    }

    private DefaultUndirectedGraph<CircuitVertex, CircuitEdge> getConnRelationship(Long diagramId, List<CircuitWires> circuitWiresList,
                                                                                Map<String, ApplianceListItem> applianceListItemMap,
                                                                                Map<NodePinKey, String> definitions) {
        //创建图
        DefaultUndirectedGraph<CircuitVertex, CircuitEdge> graph = new DefaultUndirectedGraph<>(CircuitEdge.class);

        for (CircuitWires circuitWires : circuitWiresList) {
            //获取节点相关信息
            ApplianceListItem fromApplianceListItem = applianceListItemMap.get(circuitWires.getFromNode());
            ApplianceListItem toApplianceListItem = applianceListItemMap.get(circuitWires.getToNode());

            // 创建起点
            CircuitVertex sourceVertex = new CircuitVertex(circuitWires.getFromNode(), circuitWires.getFromPin());
            sourceVertex.setPinNo(ObjectUtil.isNotNull(fromApplianceListItem) ? fromApplianceListItem.getNumber() + "-" + circuitWires.getFromPin() : "");
            sourceVertex.setNodeName(ObjectUtil.isNotNull(fromApplianceListItem) ? fromApplianceListItem.getPartName() : "");
            if (ObjectUtil.isNotNull(fromApplianceListItem) && fromApplianceListItem.getType().equals(PLUGIN.getType())) {
                sourceVertex = setPluginVertexAttribute(diagramId, sourceVertex, fromApplianceListItem);
            }

            // 创建终点
            CircuitVertex targetVertex = new CircuitVertex(circuitWires.getToNode(), circuitWires.getToPin());
            targetVertex.setPinNo(ObjectUtil.isNotNull(toApplianceListItem) ? toApplianceListItem.getNumber() + "-" + circuitWires.getToPin() : "");
            targetVertex.setNodeName(ObjectUtil.isNotNull(toApplianceListItem) ? toApplianceListItem.getPartName() : "");
            if (ObjectUtil.isNotNull(toApplianceListItem) && toApplianceListItem.getType().equals(PLUGIN.getType())) {
                targetVertex = setPluginVertexAttribute(diagramId, targetVertex, toApplianceListItem);
            }

            //创建边属性
            LineAttribute lineAttribute = LineAttribute.builder()
                    .area(circuitWires.getWireDiameter())
                    .color(circuitWires.getWireColor())
                    .build();
            CircuitEdge edge = new CircuitEdge(circuitWires.getWireNo(), lineAttribute);
            edge.setSourceDefinition(definitions.getOrDefault(new NodePinKey(circuitWires.getFromNode(), circuitWires.getFromPin()), ""));
            edge.setTargetDefinition(definitions.getOrDefault(new NodePinKey(circuitWires.getToNode(), circuitWires.getToPin()), ""));
            //添加顶点
            graph.addVertex(sourceVertex);
            graph.addVertex(targetVertex);
            //创建连接
            graph.addEdge(sourceVertex, targetVertex, edge);
        }
        return graph;
    }

    /**
     * 设置插件顶点属性
     *
     * @param diagramId         图纸编号
     * @param circuitVertex     顶点
     * @param applianceListItem 来源电器清单项
     */
    private CircuitVertex setPluginVertexAttribute(Long diagramId, CircuitVertex circuitVertex, ApplianceListItem applianceListItem) {
        //读取对插关系
        List<CircuitDockingPlugin> dockingPlugins = circuitDockingPluginService.getByDiagramId(diagramId);

        // 生成时沿用统一连接符，避免历史数据中的自定义符号影响插件编号。
        String connectorSymbol = DOCKING_CONNECTOR_SYMBOL;

        //获取所有对插关系的编号
        List<String> connectorList = new ArrayList<>();
        List<String> connectorAList = dockingPlugins.stream().map(CircuitDockingPlugin::getConnectorA).toList();
        List<String> connectorBList = dockingPlugins.stream().map(CircuitDockingPlugin::getConnectorB).toList();
        connectorList.addAll(connectorAList);
        connectorList.addAll(connectorBList);

        //编号映射插件名称map，用于构建插件名称对于关系
        Map<String, String> numberRefPluginNameMap = dockingPlugins.stream()
                .collect(Collectors.toMap(CircuitDockingPlugin::getConnectorA,
                        circuitDockingPlugin ->
                                circuitDockingPlugin.getConnectorA() + connectorSymbol + circuitDockingPlugin.getConnectorB())
                );

        numberRefPluginNameMap.putAll(dockingPlugins.stream()
                .collect(Collectors.toMap(CircuitDockingPlugin::getConnectorB,
                        circuitDockingPlugin ->
                                circuitDockingPlugin.getConnectorA() + connectorSymbol + circuitDockingPlugin.getConnectorB())
                ));

        if (ObjectUtil.isNotNull(applianceListItem)) {
            //处理对插件
            if (applianceListItem.getType().equals(PLUGIN.getType())) {
                //没有对插关系只是接到节点上的插件
                circuitVertex.setNodeType(PLUGIN.getType());
                //存在对插关系的插件
                if (connectorList.contains(applianceListItem.getNumber())) {
                    String pluginNodeNo = numberRefPluginNameMap.get(applianceListItem.getNumber());
                    CircuitVertex pluginVertex = new CircuitVertex(pluginNodeNo + "-" + circuitVertex.getPin(), circuitVertex.getPin());
                    pluginVertex.setNodeType(PLUGIN.getType());
                    pluginVertex.setNodeName(pluginNodeNo.replace(connectorSymbol, " "));
                    return pluginVertex;
                }
            }
        }
        return circuitVertex;
    }

    /**
     * 获取对接插件对应关系
     */
    private Map<String, ApplianceListItem> getDockingRelationshipMap(Long projectId, Long vehicleModelId, Collection<String> drawingNoList, Collection<ApplianceListItem> applianceListItems) throws Exception {
        // 获取所有涉及的电器清单数据
        List<ApplianceListItem> applianceListItemList = applianceListItems.stream()
                .filter(item -> drawingNoList.contains(item.getDrawingNo()))
                .toList();
        if (CollUtil.isEmpty(applianceListItemList)) {
            return Map.of();
        }

        //图纸编号->名称
        Map<String, String> drawingNoRefPartNameMap = applianceListItemList.stream()
                .collect(Collectors.toMap(ApplianceListItem::getDrawingNo, ApplianceListItem::getPartName));


        //提取对应关系
        Map<String, String> dockingRelationshipMap = extractDockingRelationship(drawingNoRefPartNameMap);
        log.info("解析出对接插件连接关系：{}", JSONUtil.toJsonStr(dockingRelationshipMap));


        //获取所有对接插件的编号
        Collection<String> dockingPluginNumberList = dockingRelationshipMap.values();

        //根据number查找到对于的图纸编号
        List<ApplianceListItem> drawingNoByNumber = getApplianceItemByNumber(projectId, vehicleModelId, dockingPluginNumberList);
        if (ObjectUtil.isNull(drawingNoByNumber)) {
            return Map.of();
        }

        Map<String, ApplianceListItem> numberRefItemMap = drawingNoByNumber.stream().collect(Collectors.toMap(ApplianceListItem::getNumber, Function.identity()));

        Map<String, ApplianceListItem> result = new HashMap<>();

        dockingRelationshipMap.forEach((drawingNo, dockingPluginNo) -> {
            ApplianceListItem item = numberRefItemMap.get(dockingPluginNo);

            if (ObjectUtil.isNull(item)) {
                // 对接插件未找到，跳过
                return;
            }

            result.put(drawingNo, item);
        });

        return result;
    }

    /**
     * 提取对接插件对应关系
     *
     */
    private Map<String, String> extractDockingRelationship(Map<String, String> drawingNoRefPartNameMap) throws Exception {
        Map<String, String> dockingRelationshipMap = new HashMap<>(drawingNoRefPartNameMap.size());
        drawingNoRefPartNameMap.forEach((drawingNo, partName) -> {
            //正则表达式提取名称，名称中的编号为对接插件接线的编号
            String rule = "[A-Za-z][A-Za-z0-9]*[0-9]+";
            Pattern compile = Pattern.compile(rule);
            Matcher matcher = compile.matcher(partName);
            if (matcher.find() && partName.contains("线束")) {
                dockingRelationshipMap.put(drawingNo, matcher.group());
            }
        });
        return dockingRelationshipMap;
    }

    /**
     * 根据编号获取电器清单数据
     *
     * @param projectId      项目ID
     * @param vehicleModelId 车型ID
     * @param numbers        编号集合
     * @return 电器清单数据
     */
    private List<ApplianceListItem> getApplianceItemByNumber(Long projectId, Long vehicleModelId, Collection<String> numbers) {
        if (CollUtil.isEmpty(numbers)) {
            return List.of();
        }
        LambdaQueryWrapper<ApplianceListItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ApplianceListItem::getProjectId, projectId)
                .eq(ApplianceListItem::getVehicleModelId, vehicleModelId)
                .in(ApplianceListItem::getNumber, numbers);
        return applianceListItemMapper.selectList(wrapper);
    }

    /**
     * 创建连接关系
     *
     * @param circuitWiresList 连接关系列表
     * @param dockingPluginMap 对接插件对应关系
     * @return 无向图
     */
    private DefaultUndirectedGraph<CircuitVertex, CircuitEdge> createConnection(Long fileId, List<CircuitWires> circuitWiresList, Map<String, ApplianceListItem> dockingPluginMap) {
        //使用默认无向图连接节点
        DefaultUndirectedGraph<CircuitVertex, CircuitEdge> graph = new DefaultUndirectedGraph<>(CircuitEdge.class);
        //对接插件节点消息
        Set<CircuitVertex.DockingPlugin> dockingPluginVertexList = new HashSet<>();
        //开始创建连接关系
        for (CircuitWires circuitWires : circuitWiresList) {
            String from = circuitWires.getFromNode();
            String to = circuitWires.getToNode();

            //创建起始点
            CircuitVertex startVertex = new CircuitVertex(from, circuitWires.getFromPin());
            //创建终点
            CircuitVertex endVertex = new CircuitVertex(to, circuitWires.getToPin());
            //边属性
            LineAttribute attribute = LineAttribute.builder()
                    .area(circuitWires.getWireDiameter())
                    .color(circuitWires.getWireColor())
                    .build();

            //添加顶点
            graph.addVertex(startVertex);
            graph.addVertex(endVertex);

            //处理对接插件
            ApplianceListItem fromDockingPlugin = dockingPluginMap.get(from);
            ApplianceListItem toDockingPlugin = dockingPluginMap.get(to);
            if (ObjectUtil.isNotNull(fromDockingPlugin)) {
                startVertex.setNodeType(CircuitNodeTypeEnum.PLUGIN.getType());
                CircuitVertex.DockingPlugin dockingPlugin = CircuitVertex.DockingPlugin.builder()
                        .sourcePluginNo(from)
                        .targetPluginNo(fromDockingPlugin.getDrawingNo())
                        .pin(circuitWires.getFromPin())
                        .build();
                startVertex.setDockingPlugin(dockingPlugin);
                dockingPluginVertexList.add(dockingPlugin);
            }

            if (ObjectUtil.isNotNull(toDockingPlugin)) {
                endVertex.setNodeType(CircuitNodeTypeEnum.PLUGIN.getType());
                CircuitVertex.DockingPlugin dockingPlugin = CircuitVertex.DockingPlugin.builder()
                        .sourcePluginNo(to)
                        .targetPluginNo(toDockingPlugin.getDrawingNo())
                        .pin(circuitWires.getToPin())
                        .build();
                endVertex.setDockingPlugin(dockingPlugin);
                dockingPluginVertexList.add(dockingPlugin);
            }

            //添加边
            graph.addEdge(startVertex, endVertex, new CircuitEdge(circuitWires.getWireNo(), attribute));
        }

        //获取对接插件节点另一端连接信息
        setDockingPluginConnection(fileId, graph, dockingPluginVertexList);
        return graph;
    }

    private void setDockingPluginConnection(Long fileId, DefaultUndirectedGraph<CircuitVertex, CircuitEdge> graph, Set<CircuitVertex.DockingPlugin> dockingPluginVertexList) {
        //节点编号
        Set<String> nodeNoList = dockingPluginVertexList.stream().map(CircuitVertex.DockingPlugin::getTargetPluginNo).collect(Collectors.toSet());
        //孔位
        Set<String> pinList = dockingPluginVertexList.stream().map(CircuitVertex.DockingPlugin::getPin).collect(Collectors.toSet());
        if (CollUtil.isEmpty(nodeNoList) || CollUtil.isEmpty(pinList)) {
            return;
        }

        Map<String, CircuitVertex.DockingPlugin> dockingPluginMap = dockingPluginVertexList.stream()
                .collect(Collectors.toMap(key -> key.getTargetPluginNo() + key.getPin(), Function.identity(),
                        (v1, v2) -> v1));

        //获取对接插件连接信息
        List<CircuitWires> dockingPluginList = getDockingPluginConnection(fileId, nodeNoList, pinList);
        log.info("获取对接插件连接信息,{}", JSONUtil.toJsonStr(dockingPluginList));
        for (CircuitWires circuitWires : dockingPluginList) {
            //创建顶点
            CircuitVertex startVertex = new CircuitVertex(circuitWires.getFromNode(), circuitWires.getFromPin());
            CircuitVertex endVertex = new CircuitVertex(circuitWires.getToNode(), circuitWires.getToPin());
            //设置对接插件类型
            if (nodeNoList.contains(circuitWires.getFromNode())) {
                startVertex.setNodeType(CircuitNodeTypeEnum.PLUGIN.getType());
                CircuitVertex.DockingPlugin dockingPlugin = dockingPluginMap.get(circuitWires.getFromNode() + circuitWires.getFromPin());
                dockingPlugin.setPin(circuitWires.getFromPin());
                startVertex.setDockingPlugin(dockingPlugin);
            }

            if (nodeNoList.contains(circuitWires.getToNode())) {
                endVertex.setNodeType(CircuitNodeTypeEnum.PLUGIN.getType());
                CircuitVertex.DockingPlugin dockingPlugin = dockingPluginMap.get(circuitWires.getToNode() + circuitWires.getToPin());
                dockingPlugin.setPin(circuitWires.getToPin());
                endVertex.setDockingPlugin(dockingPlugin);
            }

            //设置边属性
            LineAttribute lineAttribute = LineAttribute.builder()
                    .area(circuitWires.getWireDiameter())
                    .color(circuitWires.getWireColor())
                    .build();

            graph.addVertex(startVertex);
            graph.addVertex(endVertex);

            graph.addEdge(startVertex, endVertex, new CircuitEdge(circuitWires.getWireNo(), lineAttribute));
        }
    }

    /**
     * 获取连接关系详情
     */
    private CircuitGraph getConnectionDetail(Long fileMetadataId, DefaultUndirectedGraph<CircuitVertex, CircuitEdge> graph,
                                             List<ApplianceListItem> applianceListItems, Long projectId, Long vehicleModelId) {
        Map<NodePinKey, String> definitions = nodePinDefinitionResolver.resolve(projectId, vehicleModelId,
                graph.vertexSet().stream().map(vertex -> new NodePinKey(vertex.getNodeNo(), vertex.getPin())).toList());
        //电器清单数据,图纸编号->电器清单信息
        Map<String, ApplianceListItem> itemRefDataMap = applianceListItems.stream()
                .collect(Collectors.toMap(ApplianceListItem::getDrawingNo, Function.identity(), (x1, x2) -> x1));

        ConnectivityInspector<CircuitVertex, CircuitEdge> inspector =
                new ConnectivityInspector<>(graph);
        List<Set<CircuitVertex>> components = inspector.connectedSets();

        // 全图口径的「每节点接出针脚数」：判定 component / partial_component 必须用它
        Map<String, Long> pinsByNode = countPinsByNode(graph);

        List<CircuitGraph.CircuitNode> circuitNodeList = new ArrayList<>();
        CircuitGraph result = new CircuitGraph();
        result.setVehicleModelId(vehicleModelId);
        List<CircuitGraph.CircuitWires> circuitWiresList = new ArrayList<>();

        for (Set<CircuitVertex> component : components) {
            // 从原图中找出这些顶点之间的所有边
            Set<CircuitEdge> edges = graph.edgeSet().stream()
                    .filter(e -> component.contains(graph.getEdgeSource(e))
                            && component.contains(graph.getEdgeTarget(e)))
                    .collect(Collectors.toSet());

            //记录节点信息
            List<CircuitGraph.CircuitNode> nodeInfo = getNodeInfoList(component, itemRefDataMap, pinsByNode);
            circuitNodeList.addAll(nodeInfo);

            //记录边连接关系
            List<CircuitGraph.CircuitWires> list = edges.stream().map(edge -> {
                //节点连接信息
                CircuitVertex sourceVertex = graph.getEdgeSource(edge);
                CircuitVertex targetVertex = graph.getEdgeTarget(edge);
                ApplianceListItem sourceApplianceListItem = itemRefDataMap.get(sourceVertex.getNodeNo());
                ApplianceListItem targetApplianceListItem = itemRefDataMap.get(targetVertex.getNodeNo());
                CircuitGraph.PinDTO sourcePin = CircuitGraph.PinDTO.builder()
                        .nodeNo(sourceVertex.getNodeNo())
                        .pin(sourceVertex.getPin())
                        .pinNo(ObjectUtil.isNull(sourceApplianceListItem) ? "" : sourceApplianceListItem.getNumber() + "_" + sourceVertex.getPin())
                        .definition(definitions.getOrDefault(new NodePinKey(sourceVertex.getNodeNo(), sourceVertex.getPin()), ""))
                        .build();
                CircuitGraph.PinDTO targetPin = CircuitGraph.PinDTO.builder()
                        .nodeNo(targetVertex.getNodeNo())
                        .pin(targetVertex.getPin())
                        .pinNo(ObjectUtil.isNull(targetApplianceListItem) ? "" : targetApplianceListItem.getNumber() + "_" + targetVertex.getPin())
                        .definition(definitions.getOrDefault(new NodePinKey(targetVertex.getNodeNo(), targetVertex.getPin()), ""))
                        .build();

                //处理对接插件
                if (CircuitNodeTypeEnum.PLUGIN.getType().equals(sourceVertex.getNodeType())) {
                    String nodeName = setDockingPluginVertexVO(sourceVertex);
                    sourcePin.setNodeNo(nodeName);
                }

                if (CircuitNodeTypeEnum.PLUGIN.getType().equals(targetVertex.getNodeType())) {
                    String nodeName = setDockingPluginVertexVO(targetVertex);
                    targetPin.setNodeNo(nodeName);
                }

                //导线信息
                EdgeInfoVO edgeInfoVO = new EdgeInfoVO();
                LineAttribute lineAttribute = edge.getLineAttribute();
                BeanUtil.copyProperties(lineAttribute, edgeInfoVO);
                return CircuitGraph.CircuitWires.builder()
                        .lineAttribute(lineAttribute)
                        .source(sourcePin)
                        .target(targetPin)
                        .build();
            }).toList();
            circuitWiresList.addAll(list);
        }
        result.setFileMetadataId(fileMetadataId);
        result.setWires(circuitWiresList);
        result.setNodes(circuitNodeList);
        log.info("获取连接关系详情完成,{}", JSONUtil.toJsonStr(result));
        return result;
    }

    /**
     * 获取节点信息
     */
    /**
     * 统计每个节点接出的**针脚数**（全图口径）。
     *
     * <p>顶点按 {@code nodeNo + "_" + pin} 去重（见 {@link CircuitVertex#equals}），
     * 因此一个 nodeNo 对应的顶点数 = 它接出的不同针脚数。
     *
     * <p><b>必须用全图统计，不能按连通分量统计</b>：这张图常是「每根导线各自成块」的森林，
     * 同一个节点的不同 pin 会落在不同分量里；用分量内的顶点数会恒为 1，
     * 于是每个 pinCount ≥ 2 的元件都被误判成 `partial_component`（2026-09-17 实测并修复）。
     */
    private static Map<String, Long> countPinsByNode(DefaultUndirectedGraph<CircuitVertex, CircuitEdge> graph) {
        return graph.vertexSet().stream()
                .collect(Collectors.groupingBy(CircuitVertex::getNodeNo, Collectors.counting()));
    }

    private List<CircuitGraph.CircuitNode> getNodeInfoList(Set<CircuitVertex> component, Map<String, ApplianceListItem> itemRefDataMap,
                                                           Map<String, Long> pinsByNode) {
        //节点信息
        List<CircuitGraph.CircuitNode> result = new ArrayList<>();
        //节点编号去重
        Set<String> nodeNoList = new HashSet<>();

        for (CircuitVertex vertex : component) {
            if (!nodeNoList.contains(vertex.getNodeNo())) {
                //获取节点信息
                ApplianceListItem applianceListItem = itemRefDataMap.get(vertex.getNodeNo());
                CircuitGraph.CircuitNode circuitNode = CircuitGraph.CircuitNode.builder()
                        .nodeNo(vertex.getNodeNo())
                        .nodeName(vertex.getNodeName())
                        .type(vertex.getNodeType())
                        .build();

                //设置节点类型
                CircuitNodeTypeEnum circuitNodeTypeEnum = CircuitNodeTypeEnum.getByType(ObjectUtil.isNull(applianceListItem) ? "" : applianceListItem.getType());
                if (ObjectUtil.isNotNull(circuitNodeTypeEnum)) {
                    switch (circuitNodeTypeEnum) {
                        case PLUGIN -> circuitNode.setType(PLUGIN.getType());
                        case FUSE -> circuitNode.setType(FUSE.getType());
                        case GROUND -> circuitNode.setType(GROUND.getType());
                        // 电源：映射到 circuit-power（shapeOf("power") 已有对应分支），
                        // 否则电源型电器会落 default 被当成普通元件，拆分侧的边界/共享注入全部失效
                        case POWER -> circuitNode.setType(POWER.getType());
                        default -> {
                            // 「只画出了一部分针脚」= 该节点接出的针脚数 < 电器清单声明的针脚数。
                            // 针脚数取全图统计值（pinsByNode），详见 countPinsByNode 的说明。
                            long connectedPins = pinsByNode.getOrDefault(vertex.getNodeNo(), 0L);
                            if (connectedPins < Integer.parseInt(applianceListItem.getPinCount())) {
                                circuitNode.setType(PARTIAL_COMPONENT.getType());
                            } else {
                                circuitNode.setType(COMPONENT.getType());
                            }
                        }
                    }
                }
                result.add(circuitNode);
            }
            //根据节点编号去重
            nodeNoList.add(vertex.getNodeNo());
        }

        return result;
    }

    /**
     * 设置对接插件节点信息
     */
    private String setDockingPluginVertexVO(CircuitVertex circuitVertex) {
        String sourcePluginNo = circuitVertex.getDockingPlugin().getSourcePluginNo();
        String targetPluginNo = circuitVertex.getDockingPlugin().getTargetPluginNo();
        String pin = circuitVertex.getDockingPlugin().getPin();
        return String.format("%s_%s_%s", sourcePluginNo, targetPluginNo, pin);
    }

    /**
     * 发送sse消息
     *
     * @param taskId            任务id
     * @param type              任务类型
     * @param additionalDataMap 追加数据
     */
    private void sendSseMessage(String taskId, SseMessageTypeEnum type, Map<String, String> additionalDataMap) {
        Map<String, Object> data = new HashMap<>();
        data.put("type", type.getType());
        data.putAll(additionalDataMap);
        emitterManager.send(taskId, JSONUtil.toJsonStr(data));
    }

    /**
     * 生成失败的统一收尾，包括针脚匹配与布局校验失败，确保任务可以再次发起。
     * 事件与关闭流排在状态更新之前：状态写库失败不该让用户端一直转圈。
     */
    private void markGenerateFailed(String taskId, Long diagramId, String message) {
        sendSseMessage(taskId, SseMessageTypeEnum.GENERATE_CIRCUIT_AGENT_FAILED, Map.of("message", message));
        emitterManager.complete(taskId);
        circuitDiagramService.updateStatus(diagramId, CircuitDiagramStatusEnum.FAILED.getStatus());
    }
}
