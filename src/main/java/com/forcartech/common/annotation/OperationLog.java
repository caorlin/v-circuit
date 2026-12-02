package com.forcartech.common.annotation;

import java.lang.annotation.*;

/**
 * 操作日志注解，标记需要记录日志的接口方法
 *
 * @author damin
 * @date 2026/7/7
 **/
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OperationLog {
}