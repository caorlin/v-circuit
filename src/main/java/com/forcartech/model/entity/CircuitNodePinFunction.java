package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 节点针脚功能及来源，支持 PDF 提取和手动维护。 */
@Data
@TableName("circuit_node_pin_function")
public class CircuitNodePinFunction {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long projectId;
    private Long vehicleModelId;
    private Long fileMetadataId;
    /** 节点图纸编号，对应接线表中的 From / To。 */
    private String nodeCode;
    /** 原始针脚号，保留字母、连字符和前导零。 */
    private String pinNumber;
    private String componentName;
    private String definition;
    private Integer pageNumber;
    private String status;
    private Long creatorId;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    @TableLogic
    private Integer isDelete;
}
