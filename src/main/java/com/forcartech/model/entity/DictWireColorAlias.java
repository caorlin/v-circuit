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
 * 线色别名映射
 * <p>让 R/红/RED/rt/bl 等写法都命中同一个 color_code。
 * alias 统一存储归一化形式：trim + 去掉所有空格 + 全角转半角 + 小写。
 * 与基色表为软关联（仅持有 color_code），不建外键。
 * <p>按车型隔离：vehicleModelId = 0 为通用模板，车型行覆盖同名别名。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 对应表 dict_wire_color_alias
 */
@TableName(value = "dict_wire_color_alias")
@Data
public class DictWireColorAlias implements Serializable {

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
     * 归一化后的别名，同一车型内唯一
     */
    private String alias;

    /**
     * 指向基色色码（软关联）
     */
    private String colorCode;

    /**
     * 来源：system-预置 / manual-人工补
     */
    private String source;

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
