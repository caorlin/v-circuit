package com.forcartech.service.circuit;

import com.forcartech.model.entity.CircuitPinFunction;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;
import java.util.Set;

/**
 * @author damin
 * @description 针对表【circuit_pin_function(电路针脚功能表)】的数据库操作Service
 * @createDate 2026-09-04 11:04:22
 */
public interface CircuitPinFunctionService extends IService<CircuitPinFunction> {

    /**
     * 根据电路图ID删除电路针脚功能
     *
     * @param diagramId 电路图ID
     */
    boolean removeByDiagramId(Long diagramId);

    /**
     * 根据电路图ID获取电路针脚功能
     *
     * @param diagramId 电路图ID
     * @return 电路针脚功能列表
     */
    List<CircuitPinFunction> getByDiagramId(Long diagramId);

    /**
     * 根据电路图ID获取电路针脚功能
     *
     * @param wireNoList 线号列表
     * @return 电路针脚功能列表
     */
    List<CircuitPinFunction> getByWireNoList(Set<String> wireNoList);
}
