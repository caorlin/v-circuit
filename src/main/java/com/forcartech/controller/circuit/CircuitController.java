package com.forcartech.controller.circuit;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.manager.SseEmitterManager;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.CircuitWireExcel;
import com.forcartech.common.util.CircuitDockingExcel;
import com.forcartech.common.util.ExcelUtil;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.model.dto.circuit.*;
import com.forcartech.model.dto.circuit.diagram.*;
import com.forcartech.model.vo.circuit.*;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.CircuitService;
import com.forcartech.service.system.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * @author zyj
 * @date 2026/7/15 13:42
 * @description
 */
@Slf4j
@RestController
@RequestMapping("/circuit")
@Tag(name = "CircuitController", description = "电路图接口")
@RequiredArgsConstructor
public class CircuitController {
    private final CircuitService circuitService;
    private final UserService userService;
    private final SseEmitterManager emitterManager;

    @PostMapping("/create/{projectId}")
    @Operation(summary = "创建电路接口")
    @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Boolean> createCircuit(@PathVariable Long projectId, @RequestBody DiagramCreateRequest request) {
        Long vehicleModelId = request.getVehicleModelId();
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择有效的项目空间");
        ThrowUtils.throwIf(ObjectUtil.isNull(request), ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(vehicleModelId), ErrorCode.PARAMS_ERROR, "请选择有效的车型");
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(circuitService.createCircuit(projectId, request, loginUser));
    }

    @PostMapping("/wires/list")
    @Operation(summary = "获取线束接线列表")
    public BaseResponse<Page<CircuitWiresVO>> listCircuitWires(@RequestBody CircuitWiresQueryRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isNull(request.getDiagramId()), ErrorCode.PARAMS_ERROR, "请选择电路图");
        return ResultUtils.success(circuitService.listCircuitWires(request));
    }

    @PutMapping("/update/wires")
    @Operation(summary = "更新连接关系接口")
    public BaseResponse<Boolean> updateCircuitWire(@RequestBody CircuitWiresUpdateRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isNull(request.getId()), ErrorCode.PARAMS_ERROR, "连接关系id不能为空");
        return ResultUtils.success(circuitService.updateCircuitWire(request));
    }

    @GetMapping("/wires/template")
    @Operation(summary = "下载线束接线导入模板", description = "包含序号到模块代码的十一列业务字段")
    public void downloadWireTemplate(HttpServletResponse response) throws IOException {
        userService.getLoginUser();
        ByteArrayOutputStream template = new ByteArrayOutputStream();
        CircuitWireExcel.writeTemplate(template);
        ExcelUtil.setAttachmentHeader(response, "线束接线导入模板.xlsx");
        template.writeTo(response.getOutputStream());
    }

    @PostMapping("/wires/upload/{diagramId}")
    @Operation
    public BaseResponse<Boolean> uploadCircuitWires(@PathVariable Long diagramId, @RequestPart MultipartFile file) {
        ThrowUtils.throwIf(ObjectUtil.isNull(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        ThrowUtils.throwIf(file.isEmpty(), ErrorCode.PARAMS_ERROR, "线束接线列表不能为空");
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(circuitService.uploadCircuitWires(diagramId, file, loginUser));
    }


    @DeleteMapping("/wires/delete")
    @Operation(summary = "删除连接关系接口")
    public BaseResponse<Boolean> deleteCircuitWire(@RequestBody DeleteRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isNull(request.getId()), ErrorCode.PARAMS_ERROR, "连接关系id不能为空");
        return ResultUtils.success(circuitService.deleteCircuitWire(request));
    }

    @PostMapping("/wires/insert/{diagramId}")
    @Operation(summary = "新增连接关系接口")
    @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Boolean> insertCircuitWire(@PathVariable Long diagramId, @RequestBody CircuitWiresInsertRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isNull(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(circuitService.insertCircuitWire(diagramId, loginUser, request));
    }

    @PostMapping("/wires/export/{diagramId}")
    @Operation(summary = "导出线束接线列表")
    public void exportCircuitWire(@PathVariable Long diagramId, HttpServletResponse response) {
        ThrowUtils.throwIf(ObjectUtil.isNull(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        circuitService.exportCircuitWire(diagramId, response);
    }

    @GetMapping("/progress/{taskId}")
    @Operation(summary = "获取文章生成进度(SSE)")
    public SseEmitter getProgress(@PathVariable String taskId) {
        // 该接口已从 sa-token 拦截器中排除，这里在初始分发线程显式校验登录
        StpUtil.checkLogin();
        ThrowUtils.throwIf(taskId == null || taskId.trim().isEmpty(),
                ErrorCode.PARAMS_ERROR, "任务ID不能为空");

        SseEmitter emitter = emitterManager.createEmitter(taskId);

        log.info("SSE 连接已建立, taskId={}", taskId);
        return emitter;
    }


    @GetMapping("/diagram/list/{projectId}")
    @Operation(summary = "获取电路图列表")
    @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Page<CircuitDiagramListVO>> getCircuitDiagramList(@PathVariable Long projectId, DiagramQueryRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择项目");
        return ResultUtils.success(circuitService.getCircuitDiagramList(projectId, request));
    }

    @GetMapping("/diagram/{projectId}/{vehicleModelId}/{diagramId}")
    @Operation(summary = "获取电路图")
    @Parameters({
            @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "vehicleModelId", description = "车型id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH),
    })
    public BaseResponse<String> getCircuitDiagram(@PathVariable Long projectId, @PathVariable Long vehicleModelId, @PathVariable Long diagramId) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择项目");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(vehicleModelId), ErrorCode.PARAMS_ERROR, "请选择车型");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        return ResultUtils.success(circuitService.getCircuitDiagram(projectId, vehicleModelId, diagramId));
    }

    @GetMapping("/diagram/meta/{projectId}/{vehicleModelId}/{diagramId}")
    @Operation(summary = "获取电路图血缘信息", description = "编辑/查看页据此显示「这是 xx 拆出来的第 N 张」与撤销入口；不含 diagram_json")
    @Parameters({
            @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "vehicleModelId", description = "车型id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH),
    })
    public BaseResponse<CircuitDiagramMetaVO> getCircuitDiagramMeta(@PathVariable Long projectId, @PathVariable Long vehicleModelId, @PathVariable Long diagramId) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择项目");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(vehicleModelId), ErrorCode.PARAMS_ERROR, "请选择车型");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        return ResultUtils.success(circuitService.getCircuitDiagramMeta(projectId, vehicleModelId, diagramId));
    }

    @PostMapping("/diagram/delete/{projectId}/{vehicleModelId}")
    @Operation(summary = "删除电路图接口")
    @Parameters({
            @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "vehicleModelId", description = "车型id", required = true, in = ParameterIn.PATH),
    })
    public BaseResponse<Boolean> deleteCircuitDiagram(@PathVariable Long projectId, @PathVariable Long vehicleModelId, DeleteRequest request) {
        Long diagramId = request.getId();
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "项目id不能为空");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(vehicleModelId), ErrorCode.PARAMS_ERROR, "车辆模型id不能为空");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "电路图id不能为空");
        return ResultUtils.success(circuitService.deleteCircuitDiagram(projectId, vehicleModelId, diagramId));
    }

    @PostMapping("/diagram/update/{id}")
    @Operation(summary = "更新电路图接口")
    @Parameter(name = "id", description = "电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Boolean> updateCircuitDiagram(@PathVariable Long id, @RequestBody DiagramUpdateRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(id), ErrorCode.PARAMS_ERROR, "电路图id不能为空");
        return ResultUtils.success(circuitService.updateCircuitDiagram(id, request));
    }

    @PostMapping("/pin/function/list/{diagramId}")
    @Operation(summary = "获取电路图接线功能列表")
    @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Page<CircuitPinFunctionVO>> getCircuitPinFunctionList(@PathVariable Long diagramId, @RequestBody PinFunctionQueryRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        return ResultUtils.success(circuitService.getCircuitPinFunctionList(diagramId, request));
    }

    @PostMapping("/pin/function/upload/{diagramId}")
    @Operation(summary = "上传电路图针脚功能接口")
    @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Boolean> uploadCircuitPinFunction(@PathVariable Long diagramId, @RequestPart MultipartFile file) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        ThrowUtils.throwIf(file.isEmpty(), ErrorCode.PARAMS_ERROR, "请选择上传的文件");
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(circuitService.uploadCircuitPinFunction(diagramId, file, loginUser));
    }

    @PostMapping("/docking/plugin/list/{diagramId}")
    @Operation(summary = "获取电路图对插关系列表")
    @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Page<CircuitDockingPluginVO>> getCircuitDockingPluginList(@PathVariable Long diagramId, @RequestBody DockingPluginQueryRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        return ResultUtils.success(circuitService.getCircuitDockingPluginList(diagramId, request));
    }

    @GetMapping("/docking/plugin/template")
    @Operation(summary = "下载对插关系导入模板", description = "五列业务字段，连接符固定为《，可留空由系统补全")
    public void downloadDockingTemplate(HttpServletResponse response) throws IOException {
        userService.getLoginUser();
        ByteArrayOutputStream template = new ByteArrayOutputStream();
        CircuitDockingExcel.writeTemplate(template);
        ExcelUtil.setAttachmentHeader(response, "对插关系导入模板.xlsx");
        template.writeTo(response.getOutputStream());
    }

    @PostMapping("/docking/plugin/upload/{diagramId}")
    @Operation(summary = "上传电路图对插关系接口")
    @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Boolean> uploadCircuitDockingPlugin(@PathVariable Long diagramId, @RequestPart MultipartFile file) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        ThrowUtils.throwIf(file.isEmpty(), ErrorCode.PARAMS_ERROR, "请选择上传的文件");
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(circuitService.uploadCircuitDockingPlugin(diagramId, file, loginUser));
    }

    @PostMapping("/docking/plugin/save/{diagramId}")
    @Operation(summary = "保存电路图对插关系接口")
    @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Boolean> saveCircuitDockingPlugin(@PathVariable Long diagramId, @RequestBody DockingPluginSaveRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        ThrowUtils.throwIf(ObjectUtil.isNull(request), ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(circuitService.saveCircuitDockingPlugin(diagramId, request, loginUser));
    }

    @PutMapping("/docking/plugin/update/{diagramId}")
    @Operation(summary = "更新电路图对插关系接口")
    @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<Boolean> updateCircuitDockingPlugin(@PathVariable Long diagramId, @RequestBody DockingPluginUpdateRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        ThrowUtils.throwIf(ObjectUtil.isNull(request) || ObjectUtil.isNull(request.getId()), ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        return ResultUtils.success(circuitService.updateCircuitDockingPlugin(diagramId, request));
    }

    @DeleteMapping("/docking/plugin/delete")
    @Operation(summary = "删除电路图对插关系接口")
    public BaseResponse<Boolean> deleteCircuitDockingPlugin(@RequestBody DeleteRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isNull(request) || ObjectUtil.isNull(request.getId()), ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        return ResultUtils.success(circuitService.deleteCircuitDockingPlugin(request));
    }

    @PostMapping("/export/docking/plugin/{diagramId}")
    @Operation(summary = "导出电路图对插关系接口")
    @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH)
    public void exportCircuitDockingPlugin(@PathVariable Long diagramId, HttpServletResponse response) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路图");
        circuitService.exportCircuitDockingPlugin(diagramId, response);
    }

    @PostMapping("/generate/diagram/{diagramId}")
    @Operation(summary = "生成电路图接口")
    @Parameter(name = "diagramId", description = "电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<String> generateCircuitDiagram(@PathVariable Long diagramId) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择电路任务");
        return ResultUtils.success(circuitService.generateCircuitDiagram(diagramId));
    }

    @PostMapping("/split/plan/{diagramId}")
    @Operation(summary = "拆分规划接口")
    @Parameter(name = "diagramId", description = "源电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<SplitPlanVO> splitPlan(@PathVariable Long diagramId, @RequestBody SplitPlanRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择要拆分的电路图");
        ThrowUtils.throwIf(ObjectUtil.isNull(request), ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        return ResultUtils.success(circuitService.splitPlan(diagramId, request));
    }

    @PostMapping("/split/plan/{diagramId}/ai")
    @Operation(summary = "AI 拆分计划接口（M3）")
    @Parameter(name = "diagramId", description = "源电路图id", required = true, in = ParameterIn.PATH)
    public BaseResponse<AiSplitPlanVO> splitPlanByAi(@PathVariable Long diagramId,
                                                     @RequestBody AiSplitPlanRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(diagramId), ErrorCode.PARAMS_ERROR, "请选择要拆分的电路图");
        ThrowUtils.throwIf(ObjectUtil.isNull(request), ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        return ResultUtils.success(circuitService.splitPlanByAi(diagramId, request));
    }

    @PostMapping("/split/apply/{projectId}")
    @Operation(summary = "拆分落库接口")
    @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH)
    public BaseResponse<List<Long>> applySplit(@PathVariable Long projectId, @RequestBody SplitApplyRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择有效的项目空间");
        ThrowUtils.throwIf(ObjectUtil.isNull(request), ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(circuitService.applySplit(projectId, request, loginUser));
    }

    @PostMapping("/split/rollback/{projectId}")
    @Operation(summary = "拆分回滚接口")
    @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH)
    public BaseResponse<List<Long>> rollbackSplit(@PathVariable Long projectId, @RequestBody SplitRollbackRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择有效的项目空间");
        ThrowUtils.throwIf(ObjectUtil.isNull(request), ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        LoginUserVO loginUser = userService.getLoginUser();
        return ResultUtils.success(circuitService.rollbackSplit(projectId, request, loginUser));
    }

    @PostMapping("/wires/valid/{projectId}/{vehicleModelId}")
    @Operation(summary = "验证电路图连接关系接口")
    @Parameters({
            @Parameter(name = "projectId", description = "项目id", required = true, in = ParameterIn.PATH),
            @Parameter(name = "vehicleModelId", description = "车型id", required = true, in = ParameterIn.PATH)
    })
    public BaseResponse<List<WireImportIssueVO>> validCircuitWires(@PathVariable Long projectId, @PathVariable Long vehicleModelId, @RequestPart MultipartFile file) {
        ThrowUtils.throwIf(ObjectUtil.isEmpty(projectId), ErrorCode.PARAMS_ERROR, "请选择有效的项目空间");
        ThrowUtils.throwIf(ObjectUtil.isEmpty(vehicleModelId), ErrorCode.PARAMS_ERROR, "请选择有效的车型");
        ThrowUtils.throwIf(file.isEmpty(), ErrorCode.PARAMS_ERROR, "请选择上传的文件");
        return ResultUtils.success(circuitService.validCircuitWires(projectId, vehicleModelId, file));
    }
}
