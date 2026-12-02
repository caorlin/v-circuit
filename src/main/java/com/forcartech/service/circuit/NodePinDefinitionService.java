package com.forcartech.service.circuit;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.constant.RoleConstant;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.mapper.file.CircuitNodePinFunctionMapper;
import com.forcartech.mapper.file.FileMetadataMapper;
import com.forcartech.mapper.system.UserProjectMapper;
import com.forcartech.model.dto.circuit.NodePinDefinitionQueryRequest;
import com.forcartech.model.dto.circuit.NodePinDefinitionSaveRequest;
import com.forcartech.model.entity.CircuitNodePinFunction;
import com.forcartech.model.entity.FileMetadata;
import com.forcartech.model.entity.UserProject;
import com.forcartech.model.vo.circuit.NodePinDefinitionVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.vehicle.VehicleModelService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NodePinDefinitionService {
    private final CircuitNodePinFunctionMapper mapper;
    private final UserProjectMapper userProjectMapper;
    private final VehicleModelService vehicleModelService;
    private final FileMetadataMapper fileMetadataMapper;

    public Page<NodePinDefinitionVO> list(NodePinDefinitionQueryRequest request, LoginUserVO user) {
        ensureScope(request.getProjectId(), request.getVehicleModelId(), user);
        if (request.getPageNum() < 1 || request.getPageSize() == null
                || request.getPageSize() < 1 || request.getPageSize() > 500) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "分页参数无效，每页最多 500 条");
        }
        var query = scope(request.getProjectId(), request.getVehicleModelId());
        if (request.getNodeCode() != null && !request.getNodeCode().isBlank()) {
            query.eq(CircuitNodePinFunction::getNodeCode, request.getNodeCode().strip().toUpperCase(Locale.ROOT));
        }
        if (request.getDefinition() != null && !request.getDefinition().isBlank()) {
            query.like(CircuitNodePinFunction::getDefinition, request.getDefinition().strip());
        }
        // 固定分页排序并以主键打破同时间记录的平局，避免翻页时记录重复或遗漏。
        query.orderByDesc(CircuitNodePinFunction::getUpdateTime, CircuitNodePinFunction::getId);
        Page<CircuitNodePinFunction> page = mapper.selectPage(new Page<>(request.getPageNum(), request.getPageSize()), query);
        Set<Long> fileIds = page.getRecords().stream()
                .map(CircuitNodePinFunction::getFileMetadataId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> fileNames = new HashMap<>();
        if (!fileIds.isEmpty()) {
            // 仅补充本页涉及的来源文件名，查询同时限制项目和车型，避免跨项目引用泄露文件信息。
            fileMetadataMapper.selectList(new LambdaQueryWrapper<FileMetadata>()
                            .select(FileMetadata::getId, FileMetadata::getOriginalName)
                            .eq(FileMetadata::getProjectId, request.getProjectId())
                            .eq(FileMetadata::getVehicleModelId, request.getVehicleModelId())
                            .in(FileMetadata::getId, fileIds))
                    .forEach(file -> fileNames.put(file.getId(), file.getOriginalName()));
        }
        var result = new Page<NodePinDefinitionVO>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(page.getRecords().stream().map(row -> {
            var view = BeanUtil.copyProperties(row, NodePinDefinitionVO.class);
            view.setSourceFileName(fileNames.get(row.getFileMetadataId()));
            return view;
        }).toList());
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean add(NodePinDefinitionSaveRequest request, LoginUserVO user) {
        ensureScope(request.projectId(), request.vehicleModelId(), user);
        var record = new CircuitNodePinFunction();
        applyDefinition(record, request);
        record.setProjectId(request.projectId());
        record.setVehicleModelId(request.vehicleModelId());
        record.setCreatorId(user.getId());
        record.setIsDelete(0);
        record.setCreateTime(LocalDateTime.now());
        // 手动录入的来源文件保持为空，与 PDF 重新保存的覆盖范围隔离。
        if (mapper.insert(record) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "新增针脚定义失败");
        }
        return true;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean update(Long id, NodePinDefinitionSaveRequest request, LoginUserVO user) {
        ensureScope(request.projectId(), request.vehicleModelId(), user);
        CircuitNodePinFunction record = mapper.selectById(id);
        if (record == null || !Objects.equals(record.getProjectId(), request.projectId())
                || !Objects.equals(record.getVehicleModelId(), request.vehicleModelId())) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "针脚定义不存在");
        }
        // 编辑只开放定义业务字段，来源 PDF、项目、车型和创建人由已有记录确定。
        applyDefinition(record, request);
        if (mapper.updateById(record) != 1) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "针脚定义已变化，请刷新后重试");
        }
        return true;
    }

    public boolean delete(Long id, Long projectId, Long vehicleModelId, LoginUserVO user) {
        ensureScope(projectId, vehicleModelId, user);
        // 删除条件同时限定记录 ID、项目和车型，逻辑删除后导入校验也会排除该记录。
        if (mapper.delete(scope(projectId, vehicleModelId).eq(CircuitNodePinFunction::getId, id)) != 1) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "针脚定义不存在或已删除");
        }
        return true;
    }

    private void ensureScope(Long projectId, Long vehicleModelId, LoginUserVO user) {
        if (user == null || user.getId() == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        if (projectId == null || projectId <= 0 || vehicleModelId == null || vehicleModelId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请选择项目和车型");
        }
        // 分别检查项目访问权和车型归属，防止请求混用其他项目的车型 ID。
        if (!RoleConstant.ROLE_SYSTEM_ADMIN.equals(user.getRoleCode())
                && !userProjectMapper.exists(new LambdaQueryWrapper<UserProject>()
                .eq(UserProject::getUserId, user.getId()).eq(UserProject::getProjectId, projectId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ERROR, "无权访问此项目的针脚定义");
        }
        var model = vehicleModelService.getById(vehicleModelId);
        if (model == null || !Objects.equals(model.getProjectId(), projectId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "当前项目下未找到该车型");
        }
    }

    private LambdaQueryWrapper<CircuitNodePinFunction> scope(Long projectId, Long vehicleModelId) {
        return new LambdaQueryWrapper<CircuitNodePinFunction>()
                .eq(CircuitNodePinFunction::getProjectId, projectId)
                .eq(CircuitNodePinFunction::getVehicleModelId, vehicleModelId);
    }

    private void applyDefinition(CircuitNodePinFunction record, NodePinDefinitionSaveRequest request) {
        String node = requiredText(request.nodeCode(), 100, "图纸编号");
        String pin = requiredText(request.pinNumber(), 50, "针脚号");
        String definition = requiredText(request.definition(), 65_535, "功能定义");
        String name = request.componentName() == null ? "" : request.componentName().strip();
        if (name.length() > 255 || definition.getBytes(StandardCharsets.UTF_8).length > 65_535) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "器件名称或功能定义超出允许长度");
        }
        record.setNodeCode(node.toUpperCase(Locale.ROOT));
        record.setPinNumber(pin);
        record.setComponentName(name);
        record.setDefinition(definition);
        record.setStatus("已找到");
        record.setUpdateTime(LocalDateTime.now());
    }

    private String requiredText(String value, int maxLength, String label) {
        if (value == null || value.isBlank() || value.strip().length() > maxLength) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, label + "不能为空且长度不能超过 " + maxLength);
        }
        return value.strip();
    }
}
