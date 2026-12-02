package com.forcartech.model.vo.role;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/6/30 18:19
 * @description
 **/
@Data
@Schema(description = "用户角色信息")
public class RoleVO implements Serializable {
    /**
     * 角色代码(role_admin,role_user)
     */
    @Schema(description = "角色代码(role_admin,role_user)")
    private String roleCode;

    /**
     * 角色名称
     */
    @Schema(description = "角色名称")
    private String roleName;

    @Serial
    private static final long serialVersionUID = 1L;
}
