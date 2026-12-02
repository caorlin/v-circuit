package com.forcartech.model.enums;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * @author zyj
 * @date 2026/10/14 14:57
 * @description
 */
@Getter
@RequiredArgsConstructor
@Schema(description = "线导入问题枚举")
public enum WireImportIssueEnum {
    /**
     *
     */
    WIRE_NO_DUPLICATED("WIRE_NO_DUPLICATED", "重复的线号", "输入文件中的线号存在重复值"),
    APPLIANCE_NOT_FOUND("APPLIANCE_NOT_FOUND", "清单不存在该节点", "节点在清单中不存在,请确认节点编号是否正确或确认清单是否缺失数据"),
    WIRE_COLOR_NOT_FOUND("WIRE_COLOR_NOT_FOUND", "未知的导线颜色", "导线颜色未配置,请确认导线颜色是否正确或在线色配置中新增对应颜色"),
    WIRE_CONNECTION_NOT_FOUND("WIRE_CONNECTION_NOT_FOUND", "未知的连接关系", "当前连接关系在历史数据中没有该连接逻辑,请确认连接关系是否正确"),
    WIRE_PIN_COUNT_NOT_FOUND("WIRE_PIN_COUNT_NOT_FOUND", "未知的针脚数量", "未获取到对应的针脚数量,请确认电器清单中的针脚数量是否填写"),
    WIRE_PIN_COUNT_EXCEEDED("WIRE_PIN_COUNT_EXCEEDED", "针脚数量超过限制", "针脚数量超过限制,请确认电器清单或接线关系表中的针脚数量是否填写正确"),
    WIRE_PIN_DEFINITION_NOT_FOUND("WIRE_PIN_DEFINITION_NOT_FOUND", "节点针脚定义未保存", "未找到已保存的有效针脚定义，请前往「针脚查询」查找该节点并保存针脚定义后重新校验"),
    ;

    @Schema(description = "错误码")
    private final String code;
    @Schema(description = "错误类型")
    private final String type;
    @Schema(description = "错误信息")
    private final String msg;
}
