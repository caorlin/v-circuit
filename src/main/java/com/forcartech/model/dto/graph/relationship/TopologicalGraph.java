package com.forcartech.model.dto.graph.relationship;

import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @author zyj
 * @date 2026/8/27 10:03
 * @description
 */
@Data
public class TopologicalGraph implements Serializable {
    private Long fileMetadataId;
    private List<TopologicalNode> nodes;
    private List<TopologicalWires> wires;

    @Serial
    private static final long serialVersionUID = 1L;

    @Data
    @Builder
    public static class TopologicalNode implements Serializable {
        private String nodeNo;
        private String nodeName;

        @Serial
        private static final long serialVersionUID = 1L;
    }

    @Data
    @Builder
    public static class TopologicalWires implements Serializable {
        private String source;
        private String target;

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
