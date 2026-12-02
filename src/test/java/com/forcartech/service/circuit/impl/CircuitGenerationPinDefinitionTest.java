package com.forcartech.service.circuit.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forcartech.ai.tools.CircuitGraphJsonValidatorTool;
import com.forcartech.common.core.layout.LayoutScorer;
import com.forcartech.common.core.layout.engine.CircuitLayoutEngine;
import com.forcartech.common.manager.SseEmitterManager;
import com.forcartech.mapper.circuit.ApplianceListItemMapper;
import com.forcartech.mapper.circuit.CircuitWiresMapper;
import com.forcartech.mapper.file.CircuitNodePinFunctionMapper;
import com.forcartech.model.entity.*;
import com.forcartech.model.enums.CircuitDiagramStatusEnum;
import com.forcartech.model.dto.graph.x6.X6Graph;
import com.forcartech.service.circuit.CircuitDiagramService;
import com.forcartech.service.circuit.CircuitDockingPluginService;
import com.forcartech.service.circuit.NodePinDefinitionResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CircuitGenerationPinDefinitionTest {
    @Mock CircuitWiresMapper wiresMapper;
    @Mock ApplianceListItemMapper applianceMapper;
    @Mock CircuitDiagramService diagrams;
    @Mock CircuitDockingPluginService docking;
    @Mock SseEmitterManager emitters;
    @Mock TransactionTemplate transactions;
    @Mock NodePinDefinitionResolver resolver;
    @Spy CircuitLayoutEngine engine = new CircuitLayoutEngine();
    @Spy CircuitGraphJsonValidatorTool validator = new CircuitGraphJsonValidatorTool(new ObjectMapper());
    @Spy LayoutScorer scorer = new LayoutScorer();
    @InjectMocks CircuitWiresServiceImpl service;

    private final CircuitNodePinFunctionMapper definitions = mock(CircuitNodePinFunctionMapper.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "baseMapper", wiresMapper);
        ReflectionTestUtils.setField(service, "deterministicLayout", true);
        ReflectionTestUtils.setField(service, "nodePinDefinitionResolver", new NodePinDefinitionResolver(definitions));
    }

    private void standardCircuit() {
        when(wiresMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(wire("W1", "D1", "01", "D2", "H1")));
        when(applianceMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(appliance("D1", "ECU", "component"), appliance("D2", "Sensor", "component")));
    }

    @Test
    void generatesDifferentFunctionsAtEachEndWithoutLineBasedDefinitions() {
        standardCircuit();
        when(definitions.selectList(any(Wrapper.class))).thenReturn(List.of(
                definition("D1", "01", "SUPPLY"), definition("D1", "01", "SUPPLY"),
                definition("D2", "H1", "INPUT")));
        allowSaving();

        service.generateGraph("task", diagram());

        X6Graph graph = savedGraph();
        assertEquals("SUPPLY", graph.nodeById().get("D1").ports().items().getFirst().definition());
        assertEquals("INPUT", graph.nodeById().get("D2").ports().items().getFirst().definition());
        assertTrue(scorer.ruleDefinitionBoth(graph));
        verify(diagrams).updateStatus(99L, CircuitDiagramStatusEnum.COMPLETED.getStatus());
        verify(emitters).complete("task");
    }

    @Test
    void matchesOriginalPluginNodesBeforeMergingTheSamePhysicalPin() {
        when(wiresMapper.selectList(any(Wrapper.class))).thenReturn(List.of(
                wire("W1", "D1", "01", "DA", "1"), wire("W2", "DB", "1", "D2", "H1")));
        when(applianceMapper.selectList(any(Wrapper.class))).thenReturn(List.of(
                appliance("D1", "ECU", "component"), appliance("D2", "Sensor", "component"),
                appliance("DA", "CA", "plugin"), appliance("DB", "CB", "plugin")));
        CircuitDockingPlugin pair = new CircuitDockingPlugin();
        pair.setConnectorA("CA");
        pair.setConnectorB("CB");
        pair.setConnectorSymbol("《");
        when(docking.getByDiagramId(99L)).thenReturn(List.of(pair));
        when(definitions.selectList(any(Wrapper.class))).thenReturn(List.of(
                definition("D1", "01", "SUPPLY"), definition("D2", "H1", "INPUT"),
                definition("DA", "1", "A_SIDE"), definition("DB", "1", "B_SIDE")));
        allowSaving();

        service.generateGraph("task", diagram());

        var terminal = savedGraph().nodeById().get("CA《CB-1");
        assertNotNull(terminal);
        assertEquals(Set.of("A_SIDE", "B_SIDE"), terminal.ports().items().stream()
                .map(port -> port.definition()).collect(Collectors.toSet()));
    }

    @Test
    void generatesWithAnEmptyDefinitionWhenOnlyOneEndpointIsMatched() {
        standardCircuit();
        when(definitions.selectList(any(Wrapper.class)))
                .thenReturn(List.of(definition("D1", "01", "SUPPLY")));

        allowSaving();
        service.generateGraph("task", diagram());

        var graph = savedGraph();
        assertEquals("SUPPLY", graph.nodeById().get("D1").ports().items().getFirst().definition());
        assertNull(graph.nodeById().get("D2").ports().items().getFirst().definition());
        assertTrue(scorer.ruleDefinitionBoth(graph));
        verify(diagrams).updateStatus(99L, CircuitDiagramStatusEnum.COMPLETED.getStatus());
        verify(emitters).complete("task");
    }

    @Test
    void generatesWithAnEmptyDefinitionWhenSourcesConflict() {
        standardCircuit();
        when(definitions.selectList(any(Wrapper.class))).thenReturn(List.of(
                definition("D1", "01", "SUPPLY"), definition("D1", "01", "AUX"),
                definition("D2", "H1", "INPUT")));

        allowSaving();
        service.generateGraph("task", diagram());

        assertNull(savedGraph().nodeById().get("D1").ports().items().getFirst().definition());
        verify(diagrams).updateStatus(99L, CircuitDiagramStatusEnum.COMPLETED.getStatus());
    }

    @Test
    void preservesLeadingZerosAndIgnoresUnrecognisedSavedRows() {
        standardCircuit();
        var unrecognised = definition("D1", "01", "SUPPLY");
        unrecognised.setStatus("未识别针脚定义");
        when(definitions.selectList(any(Wrapper.class))).thenReturn(List.of(
                definition("D1", "1", "SUPPLY"), unrecognised, definition("D2", "H1", "INPUT")));

        allowSaving();
        service.generateGraph("task", diagram());

        assertNull(savedGraph().nodeById().get("D1").ports().items().getFirst().definition());
    }

    @Test
    void generatesSpliceConnectionsWithoutAFunctionOnThePortlessSplice() {
        when(wiresMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(wire("W1", "D1", "01", "SP_TEST", "1")));
        when(applianceMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(appliance("D1", "ECU", "component")));
        when(definitions.selectList(any(Wrapper.class)))
                .thenReturn(List.of(definition("D1", "01", "SUPPLY")));
        allowSaving();

        service.generateGraph("task", diagram());

        var graph = savedGraph();
        assertEquals("circle", graph.nodeById().get("SP_TEST").shape());
        assertEquals("SUPPLY", graph.nodeById().get("D1").ports().items().getFirst().definition());
    }

    @Test
    void generatesWithAnEmptyDefinitionForRowsAwaitingConflictReview() {
        standardCircuit();
        var conflict = definition("D1", "01", "SUPPLY");
        conflict.setStatus("定义冲突，待复核");
        when(definitions.selectList(any(Wrapper.class))).thenReturn(List.of(conflict, definition("D2", "H1", "INPUT")));

        allowSaving();
        service.generateGraph("task", diagram());

        assertNull(savedGraph().nodeById().get("D1").ports().items().getFirst().definition());
    }

    @Test
    void generatesWhenNoPinDefinitionsHaveBeenSaved() {
        standardCircuit();
        when(definitions.selectList(any(Wrapper.class))).thenReturn(List.of());
        allowSaving();

        service.generateGraph("task", diagram());

        var graph = savedGraph();
        assertEquals(2, graph.nodes().size());
        assertEquals(1, graph.edges().size());
        assertTrue(graph.nodes().stream().flatMap(node -> node.ports().items().stream())
                .allMatch(port -> port.definition() == null));
        verify(diagrams).updateStatus(99L, CircuitDiagramStatusEnum.COMPLETED.getStatus());
    }

    private void allowSaving() {
        doAnswer(call -> {
            Consumer<TransactionStatus> action = call.getArgument(0);
            action.accept(new SimpleTransactionStatus());
            return null;
        }).when(transactions).executeWithoutResult(any());
        when(diagrams.saveGraphResult(eq(99L), anyString())).thenReturn(true);
    }

    private X6Graph savedGraph() {
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(diagrams).saveGraphResult(eq(99L), json.capture());
        var report = validator.validate(json.getValue());
        assertTrue(report.valid(), report.errors().toString());
        return validator.codec().toGraph(validator.codec().readTreeLenient(json.getValue()).orElseThrow()).orElseThrow();
    }

    private CircuitDiagram diagram() {
        var diagram = new CircuitDiagram();
        diagram.setId(99L);
        diagram.setProjectId(20L);
        diagram.setVehicleModelId(30L);
        return diagram;
    }

    private ApplianceListItem appliance(String drawingNo, String number, String type) {
        var item = new ApplianceListItem();
        item.setDrawingNo(drawingNo);
        item.setNumber(number);
        item.setPartName(number);
        item.setPinCount("1");
        item.setType(type);
        return item;
    }

    private CircuitWires wire(String number, String from, String fromPin, String to, String toPin) {
        var wire = new CircuitWires();
        wire.setWireNo(number);
        wire.setFromNode(from);
        wire.setFromPin(fromPin);
        wire.setToNode(to);
        wire.setToPin(toPin);
        wire.setWireColor("B");
        wire.setWireDiameter(new BigDecimal("0.5"));
        return wire;
    }

    private CircuitNodePinFunction definition(String node, String pin, String meaning) {
        var row = new CircuitNodePinFunction();
        row.setNodeCode(node);
        row.setPinNumber(pin);
        row.setDefinition(meaning);
        row.setStatus("已找到");
        return row;
    }
}
