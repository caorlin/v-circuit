package com.forcartech.common.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author damin
 * @date 2026/6/29 14:49
 * @description 统一删除请求参数
 **/
@Data
@Schema(description = "统一删除请求参数")
public class DeleteRequest implements Serializable {
    /**
     * id
     */
    @Schema(description = "id", example = "2072955385559773186")
    private Long id;

    @Serial
    private static final long serialVersionUID = 1L;

}
