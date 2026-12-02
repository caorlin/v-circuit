package com.forcartech.model.vo.user;

import cn.dev33.satoken.stp.SaTokenInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * @author zyj
 * @date 2026/6/30 10:29
 * @description 用户登录信息
 **/
@Data
@Schema(description = "登录用户信息")
public class LoginUserVO implements Serializable {
    /**
     * 主键id
     */
    @Schema(description = "主键id")
    private Long id;

    /**
     * 用户名
     */
    @Schema(description = "用户名")
    private String username;

    /**
     * 角色代码
     */
    @Schema(description = "角色代码")
    private String roleCode;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "用户项目信息")
    private List<UserProjectVO> userProjectVO;

    private transient SaTokenInfo saTokenInfo;

    @Serial
    private static final long serialVersionUID = 1L;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "用户项目信息")
    public static class UserProjectVO implements Serializable {
        @Schema(description = "主键id")
        private Long id;
        @Schema(description = "项目名称")
        private String projectName;
    }
}
