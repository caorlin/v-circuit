package com.forcartech.common.core.color;

import lombok.Data;

/**
 * 线色解析结果。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 一次解析产出的全部信息：原始值、归一化编码、状态、双色拆分的各段色值。
 */
@Data
public class WireColorParseResult {

    /** 原始输入值（可能为 null） */
    private String raw;

    /** 归一化编码，如 {@code y/l}、{@code r}、{@code #cc0000} */
    private String code;

    /** 识别状态 */
    private WireColorStatus status;

    /** 是否双色线（左=外层、右=内层） */
    private boolean dual;

    /** 外层基色色码 */
    private String outerCode;

    /** 内层基色色码（单色线为 null） */
    private String innerCode;

    /** 外层 CSS 色值 */
    private String outerCss;

    /** 内层 CSS 色值（单色线为 null） */
    private String innerCss;

    /** 外层中文名 */
    private String outerNameZh;

    /** 内层中文名（单色线为 null） */
    private String innerNameZh;
}
