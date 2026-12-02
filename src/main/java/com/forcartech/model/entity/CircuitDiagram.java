package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serializable;
import java.time.LocalDateTime;

import lombok.Data;

/**
 * 电路图结果表
 *
 * @author zyj
 * @TableName circuit_diagram
 */
@TableName(value = "circuit_diagram")
@Data
public class CircuitDiagram implements Serializable {
    /**
     * 电路图结果ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属项目ID
     */
    private Long projectId;

    /**
     * 关联的车型ID（vehicle_model.id）
     */
    private Long vehicleModelId;

    /**
     * 拆分来源图ID（为空表示非拆分产物）
     */
    private Long sourceDiagramId;

    /**
     * 同批拆分标识（UUID，整批追溯/回滚）
     */
    private String splitGroup;

    /**
     * 电路图名称/标题
     */
    private String diagramName;

    /**
     * 电路图结果JSON数据
     */
    private String diagramJson;

    /**
     * 电路图状态：未开始：Not_Started/进行中:In_Progress/已完成:Completed/失败:Failed
     */
    private String status;

    /**
     * 创建人用户ID
     */
    private Long createdBy;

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

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}