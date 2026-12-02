package com.forcartech.mapper.circuit;

import com.forcartech.model.entity.CircuitWires;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
* @author damin
* @description 针对表【circuit_wires(线缆连接表)】的数据库操作Mapper
* @createDate 2026-09-04 14:10:10
* @Entity com.forcartech.model.entity.CircuitWires
*/
public interface CircuitWiresMapper extends BaseMapper<CircuitWires> {
    /**
     * 根据文件ID、节点编号列表和引脚列表获取线缆连接信息
     *
     * @param fileId     文件ID
     * @param nodeNoList 节点编号列表
     * @param pinList    引脚列表
     * @return 线缆连接信息列表
     */
    List<CircuitWires> getDockingPluginFromConnection(Long fileId, Set<String> nodeNoList, Collection<String> pinList);

    /**
     * 根据文件ID、节点编号列表和引脚列表获取线缆连接信息
     *
     * @param fileId     文件ID
     * @param nodeNoList 节点编号列表
     * @param pinList    引脚列表
     * @return 线缆连接信息列表
     */
    List<CircuitWires> getDockingPluginToConnection(Long fileId, Set<String> nodeNoList, Collection<String> pinList);

    /**
     * 统计「未识别（wire_color_status=2）」线色的去重原值及出现次数。
     * 用于字典维护时定位缺失的别名映射。
     *
     * @param vehicleModelId 车型ID；为空表示不限车型（兼容旧前端）
     * @return 每行含 wireColor（原值）与 cnt（次数）
     */
    @Select("<script>SELECT wire_color AS wireColor, COUNT(*) AS cnt FROM circuit_wires "
            + "WHERE wire_color_status = 2 AND wire_color IS NOT NULL AND is_delete = 0 "
            + "<if test='vehicleModelId != null'> AND vehicle_model_id = #{vehicleModelId} </if>"
            + "GROUP BY wire_color ORDER BY cnt DESC</script>")
    List<Map<String, Object>> selectUnmappedColorStats(@Param("vehicleModelId") Long vehicleModelId);

    /**
     * 列出线束接线表中出现过的车型ID，供重解析按车型分组。
     *
     * @return 去重后的车型ID（未绑定车型的历史行归入 0）
     */
    @Select("SELECT DISTINCT COALESCE(vehicle_model_id, 0) FROM circuit_wires WHERE is_delete = 0")
    List<Long> selectWireVehicleModelIds();
}




