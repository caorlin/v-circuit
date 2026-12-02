package com.forcartech.common.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * @author damin
 * @date 2026/6/29 17:25
 * @description 开启 Sa-Token 注解校验
 **/
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 注册 Sa-Token 拦截器，校验规则为 StpUtil.checkLogin() 登录校验。
        SaInterceptor saInterceptor = new SaInterceptor(handle -> {
                    SaRouter.match("/**")
                            .notMatch(
                                    "/doc.html",
                                    "/webjars/**",
                                    "/v2/api-docs",
                                    "/swagger-resources",
                                    "/configuration/ui",
                                    "/configuration/security",
                                    "/v3/api-docs/**",
                                    // SSE 进度接口：异步重新分发时 sa-token 上下文不可用，改为控制器内显式校验登录
                                    "/circuit/progress/**"
                            )
                            .check(r -> StpUtil.checkLogin());
                });

        // 异步分发（如 SSE 长连接）时 Sa-Token 上下文不可用，直接放行；
        // 登录校验已在首次请求或控制器内完成，避免重复执行 SaRouter.match 抛"上下文尚未初始化"
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
                        if (DispatcherType.ASYNC == request.getDispatcherType()) {
                            return true;
                        }
                        return saInterceptor.preHandle(request, response, handler);
                    }
                })
                .addPathPatterns("/**")
                // 退出登录接口放行：未登录时由业务层幂等处理，避免拦截器直接抛 NotLoginException
                .excludePathPatterns("/user/login", "/user/logout");
    }
}
