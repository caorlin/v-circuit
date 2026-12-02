package com.forcartech.service.circuit;

import com.forcartech.model.entity.CircuitDockingPlugin;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * @author damin
 * @description 针对表【circuit_docking_plugin(对插关系表)】的数据库操作Service
 * @createDate 2026-09-04 14:30:00
 */
public interface CircuitDockingPluginService extends IService<CircuitDockingPlugin> {
    /**
     * 根据图id删除对插关系
     *
     * @param diagramId
     */
    boolean removeByDiagramId(Long diagramId);

    /**
     * 根据电路图id获取对插关系
     *
     * @param diagramId 电路图id
     */
    List<CircuitDockingPlugin> getByDiagramId(Long diagramId);
}
