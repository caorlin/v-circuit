package com.forcartech.mapper.circuit;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.forcartech.model.entity.DictWireColorAlias;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 线色别名映射 Mapper
 *
 * @author zyj
 * @date 2026/9/16
 * @description 对应表 dict_wire_color_alias
 */
public interface DictWireColorAliasMapper extends BaseMapper<DictWireColorAlias> {

    /**
     * 按唯一键查原始行，含已被逻辑删除的记录
     *
     * <p>别名删除走 @TableLogic，删掉的别名仍占着唯一键，判重时必须能看到它。
     *
     * @param vehicleModelId 所属车型，0 为通用模板
     * @param alias          归一化别名
     * @return 命中行，未命中返回 null
     */
    @Select("SELECT id, is_delete FROM dict_wire_color_alias "
            + "WHERE vehicle_model_id = #{vehicleModelId} AND `alias` = #{alias} LIMIT 1")
    DictWireColorAlias selectRawByAlias(@Param("vehicleModelId") Long vehicleModelId,
                                        @Param("alias") String alias);

    /**
     * 物理删除指定行，仅用于清理占用唯一键的逻辑删除残留行
     *
     * @param id 主键
     * @return 影响行数
     */
    @Delete("DELETE FROM dict_wire_color_alias WHERE id = #{id}")
    int deletePhysically(@Param("id") Long id);
}
