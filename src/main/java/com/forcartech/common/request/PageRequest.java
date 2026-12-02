package com.forcartech.common.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author damin
 * @date 2026/6/29 14:51
 * @description 统一分页请求类
 **/
@Data
public class PageRequest {
    /**
     * 当前页号
     */
    @Schema(description = "页号", example = "1")
    private int pageNum = 1;

    /**
     * 页面大小
     */
    @Schema(description = "页面大小", example = "10")
    private Integer pageSize = 10;

    /**
     * 排序字段
     */
    @Schema(description = "排序字段", example = "create_time")
    private String sortField;

    /**
     * 排序顺序（默认降序）
     */
    @Schema(description = "排序顺序", example = "descend")
    private String sortOrder = "descend";

}
