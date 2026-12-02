package com.forcartech.model.vo.log;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * @author zyj
 * @date 2026/7/7 13:57
 * @description 日志视图
 **/
@Data
@Schema(description = "日志视图")
public class LogVO implements Serializable {
    /**
     * 主键
     */
    @Schema(description = "主键日志id")
    private Long id;

    /**
     * 调用用户ID（若已登录）
     */
    @Schema(description = "调用用户ID（若已登录）")
    private String  username;

    /**
     * 请求方法：GET/POST/PUT/DELETE
     */
    @Schema(description = "请求方法：GET/POST/PUT/DELETE")
    private String requestMethod;

    /**
     * 请求URI（不含域名）
     */
    @Schema(description = "请求URI（不含域名）")
    private String requestUri;

    /**
     * 请求参数（JSON格式，QueryString或RequestBody摘要）
     */
    @Schema(description = "请求参数（JSON格式，QueryString或RequestBody摘要）")
    private String requestParams;

    /**
     * HTTP响应状态码
     */
    @Schema(description = "HTTP响应状态码")
    private Integer responseStatus;

    /**
     * 接口执行耗时（毫秒）
     */
    @Schema(description = "接口执行耗时（毫秒）")
    private Integer timeCost;

    /**
     * 执行类名
     */
    @Schema(description = "执行类名")
    private String className;

    /**
     * 执行方法名
     */
    @Schema(description = "执行方法名")
    private String methodName;

    /**
     * 客户端IP
     */
    @Schema(description = "客户端IP")
    private String ipAddress;

    /**
     * User-Agent
     */
    @Schema(description = "User-Agent")
    private String userAgent;

    /**
     * 异常信息（若发生）
     */
    @Schema(description = "异常信息（若发生）")
    private String exception;

    /**
     * 记录时间
     */
    @Schema(description = "记录时间")
    private LocalDateTime createTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
