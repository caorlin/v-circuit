package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serializable;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 项目符号几何覆盖表（一行 = 一个符号的重绘几何）
 *
 * @author zyj
 * @TableName circuit_standard_symbol_geometry
 */
@TableName(value = "circuit_standard_symbol_geometry")
@Data
public class SymbolGeometry implements Serializable {
    /**
     * 主键
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属项目ID（软关联 project.id）
     */
    private Long projectId;

    /**
     * 符号登记键：circuit-component/circuit-power-box/circuit-component-incomplete/circuit-ground/circuit-terminal/circuit-twisted/circuit-relay/fuse
     */
    private String symbolKey;

    /**
     * 重绘几何 SymbolGeometry：{viewBox:{width,height},elements:[{tag,attrs,text?}]}，口径同前端 parseSymbolGeometry 白名单
     */
    private String geometry;

    /**
     * 几何来源：ai / svg-import / manual，仅审计用（排查「这张符号是模型画的还是导入的」）
     */
    private String source;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 逻辑删除：0-未删除，1-已删除
     */
    private Integer isDelete;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}