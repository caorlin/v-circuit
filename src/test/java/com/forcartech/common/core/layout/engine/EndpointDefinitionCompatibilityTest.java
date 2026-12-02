package com.forcartech.common.core.layout.engine;

import com.forcartech.model.dto.graph.LineAttribute;
import com.forcartech.model.dto.graph.relationship.CircuitGraph;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EndpointDefinitionCompatibilityTest {
    @Test
    void retainsTheHistoricalLineDefinitionForOldGraphInputs() {
        var input = new LayoutNormalizer().normalize(graph(null, null));
        assertEquals(List.of("LEGACY", "LEGACY"), input.nodes().stream()
                .flatMap(node -> node.getPorts().stream()).map(LayoutNode.Port::getDefinition).toList());
    }

    @Test
    void prefersEachEndpointDefinitionAndKeepsAnExplicitEmptyValue() {
        var input = new LayoutNormalizer().normalize(graph("", "TARGET"));
        assertEquals(List.of("", "TARGET"), input.nodes().stream()
                .flatMap(node -> node.getPorts().stream()).map(LayoutNode.Port::getDefinition).toList());
    }

    private CircuitGraph graph(String sourceDefinition, String targetDefinition) {
        var graph = new CircuitGraph();
        graph.setNodes(List.of(
                CircuitGraph.CircuitNode.builder().nodeNo("D1").type("component").build(),
                CircuitGraph.CircuitNode.builder().nodeNo("D2").type("component").build()));
        graph.setWires(List.of(CircuitGraph.CircuitWires.builder()
                .source(CircuitGraph.PinDTO.builder().nodeNo("D1").pin("01").pinNo("A-01").definition(sourceDefinition).build())
                .target(CircuitGraph.PinDTO.builder().nodeNo("D2").pin("H1").pinNo("B-H1").definition(targetDefinition).build())
                .lineAttribute(LineAttribute.builder().definition("LEGACY").build()).build()));
        return graph;
    }
}
