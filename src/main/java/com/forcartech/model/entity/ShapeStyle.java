package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serializable;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 项目形状样式覆盖表（一行 = 一个形状的样式差异）
 *
 * @author zyj
 * @TableName circuit_standard_shape_style
 */
@TableName(value = "circuit_standard_shape_style")
@Data
public class ShapeStyle implements Serializable {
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
     * 形状类型键：circuit-component/circuit-power-box/circuit-component-incomplete/fuse_box/circuit-ground/circuit-terminal/circuit-twisted/circuit-power
     */
    private String shapeKey;

    /**
     * 样式覆盖，仅存与默认不同的字段：{fill,stroke,strokeWidth,rx,fontColor,fontSize,fontWeight}
     */
    private String  tokens;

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