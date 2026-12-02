package com.forcartech.model.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/6/30 10:38
 * @description 用户登录模型
 */
@Data
@Schema(description = "用户登录模型")
public class UserLoginRequest implements Serializable {
    @Schema(description = "用户名", example = "admin")
    private String username;
    @Schema(description = "密码", example = "123456")
    private String password;

    @Serial
    private static final long serialVersionUID = 1L;
}

