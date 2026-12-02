package com.forcartech.model.dto.user;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/6/30 16:22
 * @description
 **/
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "用户信息查询接口")
public class UserQueryRequest extends PageRequest implements Serializable {
    @Schema(description = "用户名称")
    private String username;

    @Schema(description = "角色代码")
    private String roleCode;

    @Serial
    private static final long serialVersionUID = 1L;
}
