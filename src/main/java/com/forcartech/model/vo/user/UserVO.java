package com.forcartech.model.vo.user;

import com.forcartech.model.vo.role.RoleVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * @author zyj
 * @date 2026/6/30 16:13
 * @description
 **/
@Data
@Schema(description = "用户信息详情")
public class UserVO implements Serializable {
    @Schema(description = "主键id")
    private Long id;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "用户角色列表")
    List<RoleVO> roleVOList;

    @Schema(description = "创建时间", type = "DateTime")
    private LocalDateTime createTime;

    @Schema(description = "更新时间", type = "DateTime")
    private LocalDateTime updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
