package com.forcartech.common.constant;

/**
 * @author zyj
 * @date 2026/6/30 10:46
 * @description 系统常量
 **/
public interface SystemConstant {
    /**
     * 密码盐值
     */
    String SALT_USER_PASSWORD = "forcartech";

    /**
     * 用户名最短长度
     */
    int USERNAME_MIN_LENGTH = 2;

    /**
     * 密码最短长度
     */
    int PASSWORD_MIN_LENGTH = 6;

    /**
     * 用户登录状态key
     */
    String USER_LOGIN_STATE = "user_login";

    String SATOKEN_USER_LOGIN_ROLE_KEY = "satoken:loginId-find-role:";

    /**
     * sse超时时间(ms)  30分钟
     */
    Long SSE_TIME_OUT = 30 * 60 * 1000L;

    /**
     * ss重连时间(ms)
     */
    Long SSE_RECONNECT_TIME = 3000L;

}
