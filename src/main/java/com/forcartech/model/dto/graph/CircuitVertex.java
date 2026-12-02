package com.forcartech.model.dto.graph;

import com.forcartech.model.enums.CircuitNodeTypeEnum;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/15 14:34
 * @description
 */
@Setter
@Getter
public class CircuitVertex implements Serializable {
    /**
     * 图纸编号
     */
    private final String nodeNo;

    /**
     * 名称
     */
    private String nodeName;

    /**
     * 孔位
     */
    private final String pin;

    /**
     * 针脚号
     */
    private String pinNo;

    /**
     * 节点类型
     */
    private String nodeType;

    /**
     * 插件编号
     */
    private DockingPlugin dockingPlugin;

    @Data
    @Builder
    public static class DockingPlugin implements Serializable {
        private String sourcePluginNo;
        private String targetPluginNo;
        private String pin;

        @Serial
        private static final long serialVersionUID = 1L;
    }

    @Serial
    private static final long serialVersionUID = 1L;

    public CircuitVertex(String nodeNo, String pin) {
        this.nodeNo = nodeNo;
        this.pin = pin;
        if (nodeNo.toUpperCase().startsWith("SP_")) {
            this.setNodeType(CircuitNodeTypeEnum.HINGE.getType());
        }
    }

    @Override
    public String toString() {
        return nodeNo + "_" + pin;
    }

    @Override
    public boolean equals(Object o) {
        return (o instanceof CircuitVertex) && (toString().equals(o.toString()));
    }

    @Override
    public int hashCode() {
        return toString().hashCode();
    }
}
