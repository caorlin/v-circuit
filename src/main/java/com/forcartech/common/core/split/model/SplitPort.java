package com.forcartech.common.core.split.model;

/**
 * 拆分中立模型 · 端口。
 *
 * @author zyj
 * @date 2026/9/23
 * @description 由 {@code SplitGraphSource} 从双形态 JSON（nodes/edges 或 cells）抹平而来，
 * 字段与前端 X6 端口条目一一对应：{@code id} 是框外连接桩编号（pinNo），
 * {@code definition} 是框内针脚定义，{@code group} 是端口分组（top/bottom）。
 * @param id         端口 id（形如 {@code L1}/{@code R4}/{@code CN08_1}）
 * @param group      端口分组（top/bottom）
 * @param definition 针脚定义
 * @param pinNo      针脚编号
 */
public record SplitPort(String id, String group, String definition, String pinNo) {
}
