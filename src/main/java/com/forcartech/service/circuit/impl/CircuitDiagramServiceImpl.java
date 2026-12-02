package com.forcartech.service.circuit.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.model.entity.CircuitDiagram;
import com.forcartech.model.entity.FileMetadata;
import com.forcartech.model.enums.CircuitDiagramStatusEnum;
import com.forcartech.service.circuit.CircuitDiagramService;
import com.forcartech.mapper.circuit.CircuitDiagramMapper;
import com.forcartech.service.file.FileMetadataService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author damin
 * @description 针对表【circuit_diagram(电路图结果表)】的数据库操作Service实现
 * @createDate 2026-08-14 08:47:43
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CircuitDiagramServiceImpl extends ServiceImpl<CircuitDiagramMapper, CircuitDiagram>
        implements CircuitDiagramService {
    private final FileMetadataService fileMetadataService;

    @Override
    public List<CircuitDiagram> listByVehicleModelIdIn(Collection<Long> vehicleModelIdList) {
        if (CollUtil.isEmpty(vehicleModelIdList)) {
            return List.of();
        }
        LambdaQueryWrapper<CircuitDiagram> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.in(CircuitDiagram::getVehicleModelId, vehicleModelIdList);
        return list(queryWrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveCircuitDiagram(Long fileMetaDataId, Long userId, List<CircuitDiagram> circuitDiagramList) {
        if (ObjectUtil.isNull(fileMetaDataId) || fileMetaDataId <= 0) {
            log.error("文件元数据ID为空");
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件元数据ID为空");
        }

        boolean allTypeIsJson = circuitDiagramList.stream().map(CircuitDiagram::getDiagramJson).allMatch(JSONUtil::isTypeJSON);
        if (BooleanUtil.isFalse(allTypeIsJson)) {
            log.error("电路图JSON数据格式错误");
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图JSON数据格式错误");
        }

        //获取文件元数据信息
        FileMetadata fileMetadata = fileMetadataService.getById(fileMetaDataId);
        if (ObjectUtil.isNull(fileMetadata)) {
            log.error("文件元数据不存在, fileMetaDataId={}", fileMetaDataId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "文件元数据不存在");
        }

        //保存电路图信息
        List<CircuitDiagram> circuitDiagrams = circuitDiagramList.stream().peek(circuitDiagram -> {
            circuitDiagram.setCreatedBy(userId);
        }).toList();
        saveBatch(circuitDiagrams);
    }

    @Override
    public boolean saveGraphResult(Long diagramId, String result) {
        log.info("开始执行保存电路图结果, diagramId={}", diagramId);
        if (ObjectUtil.isNull(diagramId)) {
            log.error("执行保存电路图结果失败,电路图ID为空, diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图ID为空");
        }
        CircuitDiagram circuitDiagram = getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("执行保存电路图结果失败,电路图不存在, diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图不存在");
        }

        circuitDiagram.setDiagramJson(result);
        circuitDiagram.setUpdateTime(LocalDateTime.now());
        boolean success = updateById(circuitDiagram);
        if (!success) {
            log.error("执行保存电路图结果失败, diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "保存电路图结果失败");
        }
        log.info("保存电路图结果成功, diagramId={}", diagramId);
        return success;
    }

    @Override
    public void updateStatus(Long diagramId, String status) {
        log.info("开始执行保存电路图结果, diagramId={}", diagramId);
        if (ObjectUtil.isNull(diagramId)) {
            log.error("执行保存电路图结果失败,电路图ID为空, diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图ID为空");
        }
        CircuitDiagram circuitDiagram = getById(diagramId);
        if (ObjectUtil.isNull(circuitDiagram)) {
            log.error("执行保存电路图结果失败,电路图不存在, diagramId={}", diagramId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "电路图不存在");
        }
        CircuitDiagramStatusEnum diagramStatusEnum = CircuitDiagramStatusEnum.getByStatus(status);
        if (ObjectUtil.isNull(diagramStatusEnum)) {
            log.error("执行保存电路图结果失败,未知的电路图状态, status={}, diagramId={}", status, diagramId);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "电路图状态不存在");
        }
        //更新电路图状态
        circuitDiagram.setStatus(diagramStatusEnum.getStatus());
        updateById(circuitDiagram);
    }
}




