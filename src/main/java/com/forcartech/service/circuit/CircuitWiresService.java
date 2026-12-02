package com.forcartech.service.circuit;

import com.forcartech.model.dto.graph.relationship.CircuitGraph;
import com.forcartech.model.entity.ApplianceListItem;
import com.forcartech.model.entity.CircuitDiagram;
import com.forcartech.model.entity.CircuitWires;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author damin
 * @description 针对表【circuit_wires(线缆连接表)】的数据库操作Service
 * @createDate 2026-07-28 11:52:58
 */
public interface CircuitWiresService extends IService<CircuitWires> {
    /**
     * 获取电路图连接关系
     *
     * @param projectId      项目ID
     * @param vehicleModelId 车型ID
     * @param fileMetadataId 文件元数据ID
     * @return 电路图连接关系
     */
    CircuitGraph generateConnectionRelationship(Long projectId, Long vehicleModelId, Long fileMetadataId);

    /**
     * 根据文件元数据ID获取线缆连接信息
     *
     * @param fileMetadataId 文件元数据ID
     * @return 线缆连接信息列表
     */
    List<CircuitWires> getByDiagramId(Long fileMetadataId);

    /**
     * 根据节点编号和参考孔位置获取线缆连接信息
     *
     * @param fileId     文件ID
     * @param nodeNoList 节点编号集合
     * @param pinList    参考孔位置集合
     * @return 线缆连接信息列表
     */
    List<CircuitWires> getDockingPluginConnection(Long fileId, Set<String> nodeNoList, Set<String> pinList);

    /**
     * 根据项目ID、车型ID、线缆连接信息列表和电器清单列表项获取插件信息
     *
     * @param projectId          项目ID
     * @param vehicleModelId     车型ID
     * @param circuitWiresList   线缆连接信息列表
     * @param applianceListItems 电器清单列表
     * @return
     * @throws Exception
     */
    Map<String, ApplianceListItem> getDockingPlugin(Long projectId, Long vehicleModelId, List<CircuitWires> circuitWiresList, Collection<ApplianceListItem> applianceListItems) throws Exception;

    /**
     * 根据电路图ID删除线缆连接信息
     *
     * @param id 电路图ID
     */
    boolean removeByDiagramId(Long id);

    /**
     * 根据电路图信息生成线缆连接图
     *
     * @param taskId         任务ID
     * @param circuitDiagram 电路图对象
     */
    void generateGraph(String taskId, CircuitDiagram circuitDiagram);

    /**
     * 根据项目ID、车型ID和线缆编号获取线缆连接信息
     *
     * @param projectId      项目ID
     * @param vehicleModelId 车型ID
     * @param wireNo         线缆编号
     * @return 线缆连接信息
     */
    CircuitWires getByWireNo(Long projectId, Long vehicleModelId, String wireNo);

    /**
     * 根据项目ID和车型ID获取线缆连接信息
     *
     * @param projectId      项目ID
     * @param vehicleModelId 车型ID
     * @return 线缆连接信息列表
     */
    List<CircuitWires> getByProjectIdAndVehicleModelId(Long projectId, Long vehicleModelId);
}
