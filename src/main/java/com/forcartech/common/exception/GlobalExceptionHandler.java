package com.forcartech.common.exception;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotRoleException;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.multipart.MultipartException;

/**
 * @author zyj
 * @date 2026/6/29 14:45
 * @description 全局异常处理类
 */
@Slf4j
@Hidden
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MultipartException.class)
    public BaseResponse<?> multipartExceptionHandler(MultipartException e) {
        log.error("MultipartException", e);
        return ResultUtils.error(ErrorCode.PARAMS_ERROR, "文件上传请求格式不正确，请检查是否使用 multipart/form-data 方式提交");
    }

    @ExceptionHandler(BusinessException.class)
    public BaseResponse<?> businessExceptionHandler(BusinessException e) {
        log.error("BusinessException", e);
        // 对于普通请求，返回标准 JSON 响应
        return ResultUtils.error(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(RuntimeException.class)
    public BaseResponse<?> runtimeExceptionHandler(RuntimeException e) {
        log.error("RuntimeException", e);
        return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "系统错误");
    }

    /**
     * SSE/异步请求超时：属预期行为（长连接空闲到超时时间），响应已提交无法写 JSON，直接降级为 warn
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public BaseResponse<?> asyncRequestTimeoutExceptionHandler(AsyncRequestTimeoutException e) {
        log.warn("异步请求(SSE)超时,客户端连接可能已空闲超时,e={}", e.getMessage());
        return ResultUtils.error(ErrorCode.SYSTEM_ERROR, "异步请求(SSE)超时");
    }

    @ExceptionHandler(NotLoginException.class)
    public BaseResponse<?> notLoginExceptionHandler(NotLoginException e){
        log.error("NotLoginException",e);
        return ResultUtils.error(ErrorCode.NOT_LOGIN_ERROR);
    }

    @ExceptionHandler(NotRoleException.class)
    public BaseResponse<?> notLoginExceptionHandler(NotRoleException e){
        log.error("NotRoleException",e);
        return ResultUtils.error(ErrorCode.NO_AUTH_ERROR);
    }
}
