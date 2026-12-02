package com.forcartech.ai.tools;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * 拆分子 Agent 的 propose 工具（服务 §2.5.2、§3.1）。
 *
 * @author zyj
 * @date 2026/9/24
 * @description 让 agent 有机会「重算/自查」：回显一份规范化的计划骨架，供模型对照结构再出计划。
 * 本工具<b>不产 id、不产几何</b>。
 * <p><b>G5</b>：刻意<b>不标</b> {@code @Component} —— 否则会混入既有 layout/repair agent 的
 * {@code List<BaseTool>}；仅由 {@code CircuitSplitReactAgentConfig} 显式装配到拆分 agent。
 */
public class SplitPlanTool implements BaseTool {

    /** 计划骨架（契约字段与 skill 一致） */
    private static final String PLAN_SKELETON =
            "{\"parts\":[{\"key\":\"ai:0\",\"name\":\"\",\"basis\":\"AI计划\","
                    + "\"seeds\":{\"keywords\":[],\"nodeNos\":[],\"units\":[]},\"reason\":\"\"}],"
                    + "\"notes\":[],\"confidence\":0.0}";

    @Tool(name = "proposeSplit",
            description = """
                    回显一份规范化的拆分计划骨架，供你对照结构重新产出计划。
                    返回：{"parts":[{"key":"ai:0","name":"","basis":"AI计划",
                    "seeds":{"keywords":[],"nodeNos":[],"units":[]},"reason":""}],"notes":[],"confidence":0.0}
                    你只需填 parts[].name / seeds / reason；不要输出坐标、几何、端口或 nodeIds/edgeIds。
                    """)
    public String proposeSplit(
            @ToolParam(description = "整车电路语义摘要 JSON（stats/components/units/powers/blocks）") String digestJson,
            ToolContext context) {
        return PLAN_SKELETON;
    }
}
