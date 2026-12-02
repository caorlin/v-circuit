package com.forcartech.model.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @author zyj
 * @date 2026/7/1 13:48
 * @description
 **/
@Data
@Schema(description = "用户条件实体类")
public class UserAddRequest implements Serializable {
    @Schema(description = "用户名", example = "zhangsan")
    private String username;

    @Schema(description = "密码", example = "123456")
    private String password;

    @Schema(description = "角色代码", example = "admin")
    private String roleCode;

    @Schema(description = "项目ID列表", example = "[1,2,3]")
    private List<Long> projectIds;

    @Serial
    private static final long serialVersionUID = 1L;
}
