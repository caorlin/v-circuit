package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 线色基色字典
 * <p>只存单色基色；双色由两个基色在解析时组合，不进字典。
 * 字典为唯一真源，色值以数据库为准，方便人工扩展。
 * <p>按车型隔离：vehicleModelId = 0 为通用模板，车型行覆盖同名色码。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 对应表 dict_wire_color
 */
@TableName(value = "dict_wire_color")
@Data
public class DictWireColor implements Serializable {

    /**
     * 主键ID（雪花算法生成）
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属车型ID，0 表示通用模板
     */
    private Long vehicleModelId;

    /**
     * 色码，如 r/y/sb，同一车型内唯一
     */
    private String colorCode;

    /**
     * 中文名，如 红色
     */
    private String nameZh;

    /**
     * CSS 色值，如 #CC0000
     */
    private String cssHex;

    /**
     * 排序号
     */
    private Integer sortNo;

    /**
     * 是否启用：1-启用 0-停用
     */
    private Integer enabled;

    /**
     * 备注
     */
    private String remark;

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
    @TableLogic
    private Integer isDelete;

    @Serial
    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}
