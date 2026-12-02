package com.forcartech.service.impl.circuit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.model.entity.CircuitDockingPlugin;
import com.forcartech.service.circuit.CircuitDockingPluginService;
import com.forcartech.mapper.circuit.CircuitDockingPluginMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author damin
 * @description 针对表【circuit_docking_plugin(对插关系表)】的数据库操作Service实现
 * @createDate 2026-09-04 14:30:00
 */
@Service
public class CircuitDockingPluginServiceImpl extends ServiceImpl<CircuitDockingPluginMapper, CircuitDockingPlugin>
        implements CircuitDockingPluginService {

    @Override
    public boolean removeByDiagramId(Long diagramId) {
        if (diagramId == null || diagramId <= 0) {
            return false;
        }
        LambdaQueryWrapper<CircuitDockingPlugin> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(CircuitDockingPlugin::getDiagramId, diagramId);
        return remove(queryWrapper);
    }

    @Override
    public List<CircuitDockingPlugin> getByDiagramId(Long diagramId) {
        if (diagramId == null || diagramId <= 0) {
            return List.of();
        }
        LambdaQueryWrapper<CircuitDockingPlugin> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(CircuitDockingPlugin::getDiagramId, diagramId);
        return list(queryWrapper);
    }
}




