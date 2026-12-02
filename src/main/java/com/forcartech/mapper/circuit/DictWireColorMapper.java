package com.forcartech.mapper.circuit;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.forcartech.model.entity.DictWireColor;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 线色基色字典 Mapper
 *
 * @author zyj
 * @date 2026/9/16
 * @description 对应表 dict_wire_color
 */
public interface DictWireColorMapper extends BaseMapper<DictWireColor> {

    /**
     * 按唯一键查原始行，含已被逻辑删除的记录
     *
     * <p>@TableLogic 只改写内置方法的 SQL，注解里的 SQL 不会被追加 is_delete = 0，
     * 所以这里能查到「已删除但仍占用唯一键」的残留行。
     *
     * @param vehicleModelId 所属车型，0 为通用模板
     * @param colorCode      归一化色码
     * @return 命中行，未命中返回 null
     */
    @Select("SELECT id, is_delete FROM dict_wire_color "
            + "WHERE vehicle_model_id = #{vehicleModelId} AND color_code = #{colorCode} LIMIT 1")
    DictWireColor selectRawByCode(@Param("vehicleModelId") Long vehicleModelId,
                                  @Param("colorCode") String colorCode);

    /**
     * 物理删除指定行，仅用于清理占用唯一键的逻辑删除残留行
     *
     * @param id 主键
     * @return 影响行数
     */
    @Delete("DELETE FROM dict_wire_color WHERE id = #{id}")
    int deletePhysically(@Param("id") Long id);
}
