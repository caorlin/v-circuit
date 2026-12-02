package com.forcartech.common.aop;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.json.JSONUtil;
import com.forcartech.common.annotation.OperationLog;
import com.forcartech.model.entity.Log;
import com.forcartech.service.system.LogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.*;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

/**
 * 操作日志 AOP 切面
 * 通过 @OperationLog 注解拦截方法，记录接口执行情况到 sys_log 表
 *
 * @author damin
 * @date 2026/7/7
 **/
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class OperationLogAspect {

    private final LogService logService;

    private static final ThreadLocal<Log> LOG_HOLDER = new ThreadLocal<>();
    private static final ThreadLocal<Long> START_TIME_HOLDER = new ThreadLocal<>();


    @Pointcut("@annotation(com.forcartech.common.annotation.OperationLog)")
    public void operationLogPointcut() {
    }

    @Before("operationLogPointcut()")
    public void before(JoinPoint joinPoint) {
        START_TIME_HOLDER.set(System.currentTimeMillis());
        LOG_HOLDER.set(buildBaseLog(joinPoint));
    }

    @AfterReturning("operationLogPointcut()")
    public void afterReturning(JoinPoint joinPoint) {
        try {
            Log sysLog = LOG_HOLDER.get();
            if (sysLog == null) {
                return;
            }
            HttpServletResponse response = getResponse(joinPoint);
            sysLog.setResponseStatus(response != null ? response.getStatus() : 200);
            sysLog.setTimeCost((int) (System.currentTimeMillis() - START_TIME_HOLDER.get()));
            try {
                logService.asyncSaveLog(sysLog);
            } catch (Exception ex) {
                log.warn("保存操作日志失败", ex);
            }
        } finally {
            LOG_HOLDER.remove();
            START_TIME_HOLDER.remove();
        }
    }

    @AfterThrowing(pointcut = "operationLogPointcut()", throwing = "e")
    public void afterThrowing(JoinPoint joinPoint, Throwable e) {
        try {
            Log sysLog = LOG_HOLDER.get();
            if (sysLog == null) {
                return;
            }
            HttpServletResponse response = getResponse(joinPoint);
            sysLog.setResponseStatus(response != null ? response.getStatus() : 500);
            sysLog.setException(e.getClass().getName() + ": " + e.getMessage());
            sysLog.setTimeCost((int) (System.currentTimeMillis() - START_TIME_HOLDER.get()));
            try {
                logService.asyncSaveLog(sysLog);
            } catch (Exception ex) {
                log.warn("保存操作日志失败", ex);
            }
        } finally {
            LOG_HOLDER.remove();
            START_TIME_HOLDER.remove();
        }
    }

    /**
     * 构建基础日志信息
     */
    private Log buildBaseLog(JoinPoint joinPoint) {
        Log sysLog = new Log();

        // 类名和方法名
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        sysLog.setClassName(signature.getDeclaringTypeName());
        sysLog.setMethodName(signature.getName());

        // 请求参数（过滤 HttpServletRequest / HttpServletResponse）
        Object[] args = joinPoint.getArgs();
        if (args != null && args.length > 0) {
            try {
                Object[] filtered = java.util.Arrays.stream(args)
                        .filter(a -> !(a instanceof HttpServletRequest)
                                && !(a instanceof HttpServletResponse))
                        .toArray();
                if (filtered.length > 0) {
                    sysLog.setRequestParams(JSONUtil.toJsonStr(filtered));
                }
            } catch (Exception e) {
                sysLog.setRequestParams("[参数序列化失败]");
            }
        }

        // 请求信息
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            HttpServletRequest request = attributes.getRequest();
            sysLog.setRequestMethod(request.getMethod());
            sysLog.setRequestUri(request.getRequestURI());
            sysLog.setIpAddress(getClientIp(request));
            sysLog.setUserAgent(request.getHeader("User-Agent"));
        }

        // 当前登录用户
        try {
            if (StpUtil.isLogin()) {
                sysLog.setUserId(StpUtil.getLoginIdAsLong());
            }
        } catch (Exception ignored) {
        }

        return sysLog;
    }

    /**
     * 从方法参数中获取 HttpServletResponse
     */
    private HttpServletResponse getResponse(JoinPoint joinPoint) {
        for (Object arg : joinPoint.getArgs()) {
            if (arg instanceof HttpServletResponse) {
                return (HttpServletResponse) arg;
            }
        }
        return null;
    }

    /**
     * 获取客户端真实IP
     */
    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }
}