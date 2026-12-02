package com.forcartech.model.dto.graph.relationship;

import com.forcartech.model.dto.graph.LineAttribute;
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @author zyj
 * @date 2026/8/12 09:40
 * @description
 */
@Data
public class CircuitGraph implements Serializable {
    private Long fileMetadataId;
    private List<CircuitNode> nodes;
    private List<CircuitWires> wires;
    /**
     * 所属车型ID，用于按车型取线色字典；为空按通用模板解析
     */
    private Long vehicleModelId;

    @Serial
    private static final long serialVersionUID = 1L;

    @Data
    @Builder
    public static class CircuitWires implements Serializable {
        private LineAttribute lineAttribute;
        private PinDTO source;
        private PinDTO target;

        @Serial
        private static final long serialVersionUID = 1L;
    }

    @Data
    @Builder
    public static class CircuitNode implements Serializable {
        private String nodeNo;
        private String nodeName;
        private String type;

        @Serial
        private static final long serialVersionUID = 1L;
    }

    @Data
    @Builder
    public static class PinDTO implements Serializable {
        private String nodeNo;
        private String pin;
        private String pinNo;
        /** 按该端原始图纸编号和物理孔位匹配的功能，空字符串表示该端没有功能。 */
        private String definition;

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
