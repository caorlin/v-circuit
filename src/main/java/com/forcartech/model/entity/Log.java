package com.forcartech.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 系统日志表
 * @author zyj
 * @TableName sys_log
 */
@TableName(value ="sys_log")
@Data
public class Log implements Serializable {
    /**
     * 主键
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 调用用户ID（若已登录）
     */
    private Long userId;

    /**
     * 请求方法：GET/POST/PUT/DELETE
     */
    private String requestMethod;

    /**
     * 请求URI（不含域名）
     */
    private String requestUri;

    /**
     * 请求参数（JSON格式，QueryString或RequestBody摘要）
     */
    private String requestParams;

    /**
     * HTTP响应状态码
     */
    private Integer responseStatus;

    /**
     * 接口执行耗时（毫秒）
     */
    private Integer timeCost;

    /**
     * 执行类名
     */
    private String className;

    /**
     * 执行方法名
     */
    private String methodName;

    /**
     * 客户端IP
     */
    private String ipAddress;

    /**
     * User-Agent
     */
    private String userAgent;

    /**
     * 异常信息（若发生）
     */
    private String exception;

    /**
     * 记录时间
     */
    private LocalDateTime createTime;

    @Serial
    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}