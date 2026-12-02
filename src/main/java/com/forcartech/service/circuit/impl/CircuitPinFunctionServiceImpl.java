package com.forcartech.service.circuit.impl;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.model.entity.CircuitPinFunction;
import com.forcartech.service.circuit.CircuitPinFunctionService;
import com.forcartech.mapper.circuit.CircuitPinFunctionMapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

/**
 * @author damin
 * @description 针对表【circuit_pin_function(电路针脚功能表)】的数据库操作Service实现
 * @createDate 2026-09-04 11:04:22
 */
@Service
public class CircuitPinFunctionServiceImpl extends ServiceImpl<CircuitPinFunctionMapper, CircuitPinFunction>
        implements CircuitPinFunctionService {

    @Override
    public boolean removeByDiagramId(Long diagramId) {
        if (diagramId == null || diagramId <= 0) {
            return false;
        }
        LambdaQueryWrapper<CircuitPinFunction> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitPinFunction::getDiagramId, diagramId);
        return remove(wrapper);
    }

    @Override
    public List<CircuitPinFunction> getByDiagramId(Long diagramId) {
        if (diagramId == null || diagramId <= 0) {
            return List.of();
        }
        LambdaQueryWrapper<CircuitPinFunction> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CircuitPinFunction::getDiagramId, diagramId);
        return list(wrapper);
    }

    @Override
    public List<CircuitPinFunction> getByWireNoList(Set<String> wireNoList) {
        if (CollUtil.isEmpty(wireNoList)) {
            return List.of();
        }
        LambdaQueryWrapper<CircuitPinFunction> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(CircuitPinFunction::getWireNumber, wireNoList);
        return list(wrapper);
    }
}




