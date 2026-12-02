package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/**
 * 端口条目。
 *
 * @author zyj
 * @date 2026/9/15
 * @description {@code id} 就是前端绘制在节点框外的连接桩编号（pinNo）；
 * {@code definition} 是前端绘制在框内的针脚定义。均按 String 承载，不做枚举约束。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6PortItem(String id, String group, String definition, String pinNo,
                         @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, Object> args) {
    public X6PortItem(String id, String group, String definition, String pinNo) {
        this(id, group, definition, pinNo, null);
    }
}
