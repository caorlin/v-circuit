package com.forcartech.common.core.layout.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.forcartech.model.dto.graph.LineAttribute;
import com.forcartech.model.dto.graph.relationship.CircuitGraph;
import com.forcartech.model.dto.graph.x6.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class PinLayoutOptimizationTest {
    @Test
    void sharesTheFrontendSlotFormulaAndModulePlugOutset() {
        LayoutNode node = module("D1", 480, 100);
        node.setX(40);
        node.setY(80);
        node.port("01", "01", "POWER", "bottom");
        node.port("H1", "H1", "GROUND", "bottom");
        assertEquals(new PortGeometry.Anchor(160, 196, "bottom"), PortGeometry.anchor(node, "01"));
        assertEquals(new PortGeometry.Anchor(400, 196, "bottom"), PortGeometry.anchor(node, "H1"));
        node.findPort("01").orElseThrow().setAlong(96.0);
        assertEquals(136, PortGeometry.anchor(node, "01").x());
        assertEquals(Map.of("x", 96.0), PortGeometry.item(node, node.getPorts().getFirst()).args());
    }

    @Test
    void alignsBundlesWithoutChangingPinIdentityOrDefinitions() throws Exception {
        List<LayoutNode> nodes = new ArrayList<>();
        List<LayoutWire> wires = new ArrayList<>();
        LayoutNode main = module("ECU", 1400, 100);
        nodes.add(main);
        for (int branch = 0; branch < 3; branch++) {
            LayoutNode child = module("D" + branch, 220, 100);
            child.setX(branch * 360);
            child.setY(300);
            nodes.add(child);
            for (int pin = 0; pin < 3; pin++) {
                String sourcePin = "A" + branch + "-" + pin;
                String targetPin = "0" + pin;
                main.port(sourcePin, sourcePin, "FUNCTION_" + sourcePin, "bottom");
                child.port(targetPin, targetPin, "FUNCTION_" + targetPin, "top");
                wires.add(new LayoutWire("W" + branch + pin, "ECU", child.getId(), sourcePin, targetPin,
                        "", "B", BigDecimal.ONE, false));
            }
        }
        Set<String> identities = identities(nodes);
        NodeAutoSizer.applyConnected(nodes, wires);
        var before = LayoutQuality.evaluate(nodes, wires);
        writeFixture("layout-bundles-before.json", nodes, wires);

        var after = PinLayoutOptimizer.optimize(nodes, wires);

        writeFixture("layout-bundles-after.json", nodes, wires);
        assertEquals(identities, identities(nodes));
        assertTrue(after.metrics().alignmentRate() > before.metrics().alignmentRate());
        assertTrue(after.metrics().bendCount() < before.metrics().bendCount());
        assertTrue(after.score() < before.score());
        assertEquals(0, after.metrics().overlapPairs());
        assertEquals(0, after.metrics().diagonalSegments());
        assertTrue(after.metrics().crossingCount() <= before.metrics().crossingCount());
        var children = nodes.stream().filter(n -> !"ECU".equals(n.getId()))
                .sorted(java.util.Comparator.comparingDouble(LayoutNode::getX)).toList();
        for (int i = 1; i < children.size(); i++) {
            assertTrue(children.get(i).getX() - children.get(i - 1).right() >= 48);
        }
        System.out.printf("Bundle regression: before=%s length=%.1f; after=%s length=%.1f%n",
                before.metrics().summary(), before.wireLength(), after.metrics().summary(), after.wireLength());
    }

    @Test
    void keepsCustomPortPositionsAcrossJsonRoundTripAndCountsActualLabelGaps() throws Exception {
        X6Node node = new X6Node("D1", "circuit-component", "ECU", new X6Position(0.0, 0.0),
                new X6Size(600.0, 100.0), new X6Ports(List.of(
                new X6PortItem("01", "bottom", "LONG_FUNCTION", "01", Map.of("x", 100.0)),
                new X6PortItem("H1", "bottom", "LONG_FUNCTION", "H1", Map.of("x", 108.0)))));
        var mapper = new ObjectMapper();
        var restored = mapper.readValue(mapper.writeValueAsBytes(node), X6Node.class);
        assertEquals(node, restored);
        assertEquals(1.0, LayoutMetrics.labelOverlapRate(new X6Graph(List.of(restored), List.of(), "deterministic")));
        assertNull(mapper.readValue("{\"id\":\"01\",\"group\":\"top\"}", X6PortItem.class).args());
    }

    @Test
    void checksCrossingsBetweenDifferentPinsOfTheSameTwoDevices() {
        X6Node top = new X6Node("A", "circuit-component", "A", new X6Position(0.0, 0.0),
                new X6Size(200.0, 100.0), new X6Ports(List.of(
                new X6PortItem("1", "bottom", "", "1"), new X6PortItem("2", "bottom", "", "2"))));
        X6Node bottom = new X6Node("B", "circuit-component", "B", new X6Position(0.0, 400.0),
                new X6Size(200.0, 100.0), new X6Ports(List.of(
                new X6PortItem("1", "top", "", "1"), new X6PortItem("2", "top", "", "2"))));
        X6Edge first = edge("1", "2", List.of(new X6Position(50.0, 200.0), new X6Position(150.0, 200.0)));
        X6Edge second = edge("2", "1", List.of(new X6Position(150.0, 160.0), new X6Position(100.0, 160.0),
                new X6Position(100.0, 280.0), new X6Position(50.0, 280.0)));
        assertTrue(LayoutMetrics.of(new X6Graph(List.of(top, bottom), List.of(first, second), "deterministic"))
                .crossingCount() > 0);
    }

    @Test
    void reservesSpaceForDenseBoundariesAndCompactsSparseBoundaries() {
        assertTrue(LayerSpacing.gap(100, 1) < LayoutConstants.RANK_GAP);
        assertTrue(LayerSpacing.gap(100, 15) > LayerSpacing.gap(100, 1));
        assertEquals(0, LayerSpacing.gap(100, 15) % LayoutConstants.GRID_STEP);
        assertTrue(LayerSpacing.gap(100, 0) >= PortGeometry.PLUG_OUTSET * 2 + 32);
    }

    @Test
    void keepsManualSizesTopologyAndDeterministicOutputThroughTheCompleteEngine() throws Exception {
        var engine = new CircuitLayoutEngine();
        CircuitGraph input = graph();
        var first = engine.layoutWithReport(input, Map.of("D1", new double[]{608, 104})).graph();
        var second = engine.layoutWithReport(input, Map.of("D1", new double[]{608, 104})).graph();
        assertEquals(first, second);
        assertEquals(new X6Size(608.0, 104.0), first.nodeById().get("D1").size());
        assertEquals(4, first.edges().size());
        for (X6Edge edge : first.edges()) {
            assertTrue(first.nodeById().get(edge.source().cell()).findPort(edge.source().port()).isPresent());
            assertTrue(first.nodeById().get(edge.target().cell()).findPort(edge.target().port()).isPresent());
        }
        var metrics = LayoutMetrics.of(first);
        assertEquals(0, metrics.overlapPairs());
        assertEquals(0, metrics.diagonalSegments());
        assertEquals(1.0, metrics.gridSnapRate());
        Files.writeString(Path.of("target/layout-engine-after.json"), new ObjectMapper().writeValueAsString(first));
    }

    private static X6Edge edge(String sourcePin, String targetPin, List<X6Position> vertices) {
        return new X6Edge(new X6Terminal("A", sourcePin), new X6Terminal("B", targetPin), List.of(), null, null, vertices);
    }

    @Test
    void preservesPluginIdentityAndSpliceConnectivityWithSharedGround() {
        var input = new CircuitGraph();
        input.setNodes(List.of(
                CircuitGraph.CircuitNode.builder().nodeNo("ECU").type("component").build(),
                CircuitGraph.CircuitNode.builder().nodeNo("IC90M_IC90F").type("plugin").build(),
                CircuitGraph.CircuitNode.builder().nodeNo("D1").type("component").build(),
                CircuitGraph.CircuitNode.builder().nodeNo("D2").type("component").build(),
                CircuitGraph.CircuitNode.builder().nodeNo("D3").type("component").build(),
                CircuitGraph.CircuitNode.builder().nodeNo("SP1").type("hinge").build(),
                CircuitGraph.CircuitNode.builder().nodeNo("GND1").type("ground").build()));
        input.setWires(List.of(connection("ECU", "01", "IC90M_IC90F", "1"),
                connection("IC90M_IC90F", "1", "D1", "H1"),
                connection("ECU", "02", "IC90M_IC90F", "2"),
                connection("IC90M_IC90F", "2", "D2", "H1"),
                connection("D1", "1-2", "SP1", "1"),
                connection("D2", "1-2", "SP1", "2"),
                connection("ECU", "03", "D3", "H1"),
                connection("D3", "1-2", "SP1", "4"),
                connection("SP1", "3", "GND1", "1")));
        var graph = new CircuitLayoutEngine().layout(input);
        var terminals = graph.nodes().stream().filter(n -> "circuit-terminal".equals(n.shape())).toList();
        assertEquals(2, terminals.size());
        assertEquals(Set.of("IC90M_IC90F"), terminals.stream().map(X6Node::groupId).collect(Collectors.toSet()));
        var splices = graph.nodes().stream().filter(n -> "circle".equals(n.shape())).toList();
        assertEquals(4, splices.size());
        assertEquals(1, splices.stream().map(n -> n.position().y()).distinct().count());
        assertTrue(graph.edges().size() >= input.getWires().size());
        for (var edge : graph.edges()) {
            assertTrue(graph.nodeById().containsKey(edge.source().cell()));
            assertTrue(graph.nodeById().containsKey(edge.target().cell()));
            if (edge.source().port() != null) assertTrue(graph.nodeById().get(edge.source().cell()).findPort(edge.source().port()).isPresent());
            if (edge.target().port() != null) assertTrue(graph.nodeById().get(edge.target().cell()).findPort(edge.target().port()).isPresent());
        }
        assertEquals(0, LayoutMetrics.of(graph).overlapPairs());
        assertEquals(0, LayoutMetrics.of(graph).diagonalSegments());
    }

    private static CircuitGraph.CircuitWires connection(String source, String sourcePin, String target, String targetPin) {
        return CircuitGraph.CircuitWires.builder()
                .source(CircuitGraph.PinDTO.builder().nodeNo(source).pin(sourcePin).pinNo(sourcePin).definition("SOURCE").build())
                .target(CircuitGraph.PinDTO.builder().nodeNo(target).pin(targetPin).pinNo(targetPin).definition("TARGET").build())
                .lineAttribute(LineAttribute.builder().color("B").build()).build();
    }

    private static LayoutNode module(String id, double width, double height) {
        return new LayoutNode(id, "component", "circuit-component", id, width, height, 1, null, null, null, false);
    }

    private static Set<String> identities(List<LayoutNode> nodes) {
        return nodes.stream().flatMap(n -> n.getPorts().stream()
                .map(p -> n.getId() + "/" + p.getId() + "/" + p.getPinNo() + "/" + p.getDefinition())).collect(Collectors.toSet());
    }

    private static void writeFixture(String name, List<LayoutNode> nodes, List<LayoutWire> wires) throws Exception {
        var routes = LayoutQuality.routes(nodes, wires);
        var graph = new X6Graph(nodes.stream().map(n -> LayoutQuality.node(n, 0, 0)).toList(),
                wires.stream().map(w -> new X6Edge(new X6Terminal(w.getSourceId(), w.getSourcePortId()),
                        new X6Terminal(w.getTargetId(), w.getTargetPortId()), List.of(), null, null, routes.get(w.key()))).toList(),
                "deterministic");
        Files.writeString(Path.of("target", name), new ObjectMapper().writeValueAsString(graph));
    }

    private static CircuitGraph graph() {
        var graph = new CircuitGraph();
        graph.setNodes(List.of("ECU", "D1", "D2").stream()
                .map(id -> CircuitGraph.CircuitNode.builder().nodeNo(id).type("component").build()).toList());
        List<CircuitGraph.CircuitWires> wires = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String target = i < 2 ? "D1" : "D2";
            String pin = String.valueOf(i + 1);
            wires.add(CircuitGraph.CircuitWires.builder()
                    .source(CircuitGraph.PinDTO.builder().nodeNo("ECU").pin(pin).pinNo(pin).definition("SOURCE" + pin).build())
                    .target(CircuitGraph.PinDTO.builder().nodeNo(target).pin(pin).pinNo(pin).definition("TARGET" + pin).build())
                    .lineAttribute(LineAttribute.builder().definition("").build()).build());
        }
        graph.setWires(wires);
        return graph;
    }
}
