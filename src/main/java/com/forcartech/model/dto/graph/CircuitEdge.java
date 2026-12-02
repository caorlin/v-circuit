package com.forcartech.model.dto.graph;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.jgrapht.graph.DefaultEdge;

import java.io.Serial;
import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/7/15 14:37
 * @description
 */
@Data
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class CircuitEdge extends DefaultEdge implements Serializable {
    private String wireNumber;
    private LineAttribute lineAttribute;
    /** 在对插节点合并前按原始端点匹配，分别保留导线两端的功能。 */
    private String sourceDefinition;
    private String targetDefinition;

    public CircuitEdge(String wireNumber, LineAttribute lineAttribute) {
        this.wireNumber = wireNumber;
        this.lineAttribute = lineAttribute;
    }

    @Serial
    private static final long serialVersionUID = 1L;
}
