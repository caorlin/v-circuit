package com.forcartech.mapper.project;

import com.forcartech.model.entity.SymbolGeometry;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;

/**
* @author damin
* @description 针对表【circuit_standard_symbol_geometry(项目符号几何覆盖表（一行 = 一个符号的重绘几何）)】的数据库操作Mapper
* @createDate 2026-09-21 09:16:24
* @Entity com.forcartech.model.entity.SymbolGeometry
*/
public interface SymbolGeometryMapper extends BaseMapper<SymbolGeometry> {

    /**
     * 物理清除某项目下某符号的几何行（<b>含被逻辑删除的行</b>）。
     *
     * <p>唯一键 {@code uk_project_symbol(project_id, symbol_key)} 是<b>物理</b>唯一键，
     * 而逻辑删除只把 {@code is_delete} 置 1、行还在表里：此时 {@code selectOne} 查不到
     * （自带 {@code is_delete = 0}）、{@code updateById} 也改不到（WHERE 同样带
     * {@code is_delete = 0}），再插一条就会撞唯一键。所以覆盖写入前先用本方法清掉残留行。
     *
     * <p>这里刻意用原生 SQL：MyBatis-Plus 的逻辑删除由 {@code core/injector/methods/*} 里
     * 内置方法的 SQL 生成阶段注入（无全局逻辑删除拦截器），不会改写注解里的自定义语句，
     * 正好满足「要删就连逻辑删的行一起删」的诉求。
     *
     * @param projectId 项目ID
     * @param symbolKey 符号登记键
     * @return 实际删除行数
     */
    @Delete("DELETE FROM circuit_standard_symbol_geometry "
            + "WHERE project_id = #{projectId} AND symbol_key = #{symbolKey}")
    int deletePhysically(@Param("projectId") Long projectId, @Param("symbolKey") String symbolKey);
}
