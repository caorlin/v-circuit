package com.forcartech.model.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 分组依据文案枚举（逐字对齐接口文档 §3.2）。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 已实现：{@link #KEYWORD} / {@link #RESIDUAL} / {@link #HARNESS_GROUP} / {@link #MODULE}
 * / {@link #PREFIX} / {@link #CONNECTED}；预留（M2/M3）：{@link #POWER_RAIL} / {@link #CONTAINER}
 * / {@link #AI_PLAN} / {@link #MANUAL}。
 */
@Getter
@RequiredArgsConstructor
public enum SplitBasisEnum {

    /** 关键词 */
    KEYWORD("关键词"),
    /** 自动补齐（残差组） */
    RESIDUAL("自动补齐"),
    /** 手画线束组 */
    HARNESS_GROUP("手画线束组"),
    /** 模块码 */
    MODULE("模块码"),
    /** 元件编号前缀 */
    PREFIX("元件编号前缀"),
    /** 线路连接关系 */
    CONNECTED("线路连接关系"),
    /** 供电轨（M2 预留） */
    POWER_RAIL("供电轨"),
    /** 保险丝盒（M2 预留） */
    CONTAINER("保险丝盒"),
    /** AI 计划（M3 预留） */
    AI_PLAN("AI计划"),
    /** 功能系统（M4：按系统归属分组，公共节点纳入不穿透） */
    FUNCTION("功能系统"),
    /** 手工（预留） */
    MANUAL("手工");

    /** 文案 */
    private final String text;
}
