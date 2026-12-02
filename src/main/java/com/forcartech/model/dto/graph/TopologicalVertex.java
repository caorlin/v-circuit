package com.forcartech.model.dto.graph;

import lombok.Getter;
import lombok.Setter;

import java.util.Objects;

/**
 * @author zyj
 * @date 2026/8/27 10:23
 * @description
 */
@Setter
@Getter
public class TopologicalVertex {
    /**
     * 图纸编号
     */
    private final String nodeNo;

    /**
     * 名称
     */
    private String nodeName;

    public TopologicalVertex(String nodeNo) {
        this.nodeNo = nodeNo;
    }

    @Override
    public String toString() {
        return nodeNo;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TopologicalVertex)) {
            return false;
        }
        return Objects.equals(this.nodeNo, ((TopologicalVertex) o).nodeNo);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(nodeNo);
    }
}
