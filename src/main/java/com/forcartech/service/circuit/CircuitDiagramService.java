package com.forcartech.service.circuit;

import com.forcartech.model.entity.CircuitDiagram;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * @author damin
 * @description 针对表【circuit_diagram(电路图结果表)】的数据库操作Service
 * @createDate 2026-08-14 08:47:43
 */
public interface CircuitDiagramService extends IService<CircuitDiagram> {

    /**
     * 根据车辆模型ID列表查询电路图
     *
     * @param vehicleModelIdList 车辆模型ID列表
     * @return 电路图列表
     */
    List<CircuitDiagram> listByVehicleModelIdIn(Collection<Long> vehicleModelIdList);

    /**
     * 保存电路图
     *
     * @param fileMetaDataId     文件元数据ID
     * @param userId             用户ID
     * @param circuitDiagramList 电路图列表
     */
    void saveCircuitDiagram(Long fileMetaDataId, Long userId, List<CircuitDiagram> circuitDiagramList);

    /**
     * 保存电路图结果
     *
     * @param diagramId  电路图ID
     * @param result   结果
     */
    boolean saveGraphResult(Long diagramId, String result);

    /**
     * 更新电路图状态
     *
      * @param diagramId 电路图ID
      * @param status  状态
     */
    void updateStatus(Long diagramId, String status);
}
