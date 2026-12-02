package com.forcartech.model.dto.log;

import com.forcartech.common.request.PageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/7 14:06
 * @description
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "日志查询请求参数")
public class LogQueryRequest extends PageRequest implements Serializable {
    @Schema(description = "用户名")
    private String username;

    @Serial
    private static final long serialVersionUID = 1L;
}
