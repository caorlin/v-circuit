package com.forcartech.mapper.file;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.forcartech.model.entity.CircuitNodePinFunction;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface CircuitNodePinFunctionMapper extends BaseMapper<CircuitNodePinFunction> {
    /** 在来源文件行锁保护下替换指定节点的结果，同时清理以前逻辑删除的记录。 */
    @Delete("""
            <script>
            DELETE FROM circuit_node_pin_function
            WHERE file_metadata_id = #{fileMetadataId}
              AND node_code IN
              <foreach collection="nodeCodes" item="code" open="(" separator="," close=")">
                #{code}
              </foreach>
            </script>
            """)
    int deleteByFileAndNodes(@Param("fileMetadataId") Long fileMetadataId,
                             @Param("nodeCodes") List<String> nodeCodes);

    @Insert("""
            <script>
            INSERT INTO circuit_node_pin_function
              (id, project_id, vehicle_model_id, file_metadata_id, node_code, pin_number,
               component_name, definition, page_number, status, creator_id)
            VALUES
            <foreach collection="rows" item="row" separator=",">
              (#{row.id}, #{row.projectId}, #{row.vehicleModelId}, #{row.fileMetadataId},
               #{row.nodeCode}, #{row.pinNumber}, #{row.componentName}, #{row.definition},
               #{row.pageNumber}, #{row.status}, #{row.creatorId})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("rows") List<CircuitNodePinFunction> rows);
}
