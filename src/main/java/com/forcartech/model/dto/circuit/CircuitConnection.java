package com.forcartech.model.dto.circuit;

import lombok.Data;

import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/10/13 11:03
 * @description
 */
@Data
public class CircuitConnection implements Serializable {
    private String fromNode;
    private String toNode;
    private String fromPin;
    private String toPin;

    @Override
    public String toString() {
        return String.format("%s_%s -> %s_%s", fromNode, fromPin, toNode, toPin);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof CircuitConnection that)) {
            return false;
        }
        return toString().equals(that.toString());
    }

    @Override
    public int hashCode() {
        return toString().hashCode();
    }
}
