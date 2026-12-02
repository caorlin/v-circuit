package com.forcartech.model.dto.project;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 保存熔丝色请求
 *
 * @author zyj
 * @date 2026/9/21
 */
@Data
@Schema(description = "保存熔丝色请求")
public class StandardFuseColorSaveRequest implements Serializable {

    @Schema(description = "熔丝形状键：fuse_5a/fuse_7_5a/fuse_10a/fuse_15a/fuse_20a/fuse_25a/fuse_30a/fuse_40a/fuse_large",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String fuseKey;

    @Schema(description = "熔丝带颜色 #rrggbb", requiredMode = Schema.RequiredMode.REQUIRED)
    private String color;

    @Serial
    private static final long serialVersionUID = 1L;
}