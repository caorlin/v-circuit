package com.forcartech.service.circuit.impl;

import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.util.CircuitDockingExcel;
import com.forcartech.model.dto.circuit.DockingPluginSaveRequest;
import com.forcartech.model.dto.circuit.DockingPluginUpdateRequest;
import com.forcartech.model.entity.CircuitDiagram;
import com.forcartech.model.entity.CircuitDockingPlugin;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.CircuitDiagramService;
import com.forcartech.service.circuit.CircuitDockingPluginService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CircuitDockingImportTest {
    @Mock CircuitDiagramService circuitDiagramService;
    @Mock CircuitDockingPluginService circuitDockingPluginService;
    @InjectMocks CircuitServiceImpl service;

    @ParameterizedTest
    @ValueSource(strings = {"", ">>", "《"})
    void importsTheFirstDataRowAndAlwaysUsesTheFixedSymbol(String inputSymbol) throws Exception {
        allowDiagram();
        when(circuitDockingPluginService.saveBatch(any(Collection.class))).thenReturn(true);

        assertTrue(service.uploadCircuitDockingPlugin(3L,
                workbook(List.<String[]>of(new String[]{"线束A", "001", inputSymbol, "线束B", "IC01_B"})), user()));

        ArgumentCaptor<Collection<CircuitDockingPlugin>> saved = ArgumentCaptor.forClass(Collection.class);
        verify(circuitDockingPluginService).saveBatch(saved.capture());
        assertEquals(1, saved.getValue().size());
        CircuitDockingPlugin row = saved.getValue().iterator().next();
        assertEquals("001", row.getConnectorA());
        assertEquals("IC01_B", row.getConnectorB());
        assertEquals("《", row.getConnectorSymbol());
        assertEquals(1L, row.getProjectId());
        assertEquals(2L, row.getVehicleModelId());
        assertEquals(3L, row.getDiagramId());
        assertEquals(4L, row.getCreatorId());
    }

    @Test
    void ignoresRowsThatOnlyContainTheFixedSymbolAndKeepsAllValidRelations() throws Exception {
        allowDiagram();
        when(circuitDockingPluginService.saveBatch(any(Collection.class))).thenReturn(true);
        assertTrue(service.uploadCircuitDockingPlugin(3L, workbook(List.of(
                new String[]{"A", "IC01", "", "B", "IC02"},
                new String[]{"", "", "《", "", ""},
                new String[]{"C", "IC03", "-", "D", "IC04"})), user()));
        ArgumentCaptor<Collection<CircuitDockingPlugin>> saved = ArgumentCaptor.forClass(Collection.class);
        verify(circuitDockingPluginService).saveBatch(saved.capture());
        assertEquals(List.of("IC01", "IC03"), saved.getValue().stream().map(CircuitDockingPlugin::getConnectorA).toList());
        assertTrue(saved.getValue().stream().allMatch(row -> "《".equals(row.getConnectorSymbol())));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsEmptyTemplatesWithoutDeletingExistingData(boolean symbolOnly) throws Exception {
        allowDiagram();
        var rows = symbolOnly ? List.<String[]>of(new String[]{"", "", "《", "", ""}) : List.<String[]>of();
        var error = assertThrows(BusinessException.class, () -> service.uploadCircuitDockingPlugin(3L, workbook(rows), user()));
        assertTrue(error.getMessage().contains("没有有效数据"));
        verifyNoInteractions(circuitDockingPluginService);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsMissingConnectorsBeforeReplacingExistingRows(boolean missingA) throws Exception {
        allowDiagram();
        var error = assertThrows(BusinessException.class, () -> service.uploadCircuitDockingPlugin(3L,
                workbook(List.<String[]>of(new String[]{"A", missingA ? "" : "IC01", "《", "B", missingA ? "IC02" : ""})), user()));
        assertTrue(error.getMessage().contains(missingA ? "插件A为空" : "插件B为空"));
        verifyNoInteractions(circuitDockingPluginService);
    }

    @Test
    void alsoEnforcesTheSymbolForManualAddAndUpdate() {
        allowDiagram();
        var add = new DockingPluginSaveRequest();
        add.setConnectorA("IC01");
        add.setConnectorB("IC02");
        add.setConnectorSymbol(">>");
        when(circuitDockingPluginService.save(any(CircuitDockingPlugin.class))).thenReturn(true);
        assertTrue(service.saveCircuitDockingPlugin(3L, add, user()));
        ArgumentCaptor<CircuitDockingPlugin> saved = ArgumentCaptor.forClass(CircuitDockingPlugin.class);
        verify(circuitDockingPluginService).save(saved.capture());
        assertEquals("《", saved.getValue().getConnectorSymbol());

        var existing = new CircuitDockingPlugin();
        existing.setId(5L);
        existing.setConnectorSymbol(">>");
        when(circuitDockingPluginService.getById(5L)).thenReturn(existing);
        when(circuitDockingPluginService.updateById(existing)).thenReturn(true);
        var update = new DockingPluginUpdateRequest();
        update.setId(5L);
        update.setConnectorA("IC01");
        update.setConnectorB("IC02");
        assertTrue(service.updateCircuitDockingPlugin(3L, update));
        assertEquals("《", existing.getConnectorSymbol());
    }

    private void allowDiagram() {
        var diagram = new CircuitDiagram();
        diagram.setId(3L);
        diagram.setProjectId(1L);
        diagram.setVehicleModelId(2L);
        when(circuitDiagramService.getById(3L)).thenReturn(diagram);
    }

    private LoginUserVO user() {
        var user = new LoginUserVO();
        user.setId(4L);
        return user;
    }

    private MockMultipartFile workbook(List<String[]> rows) throws Exception {
        try (var template = new ByteArrayOutputStream(); var filled = new ByteArrayOutputStream()) {
            CircuitDockingExcel.writeTemplate(template);
            try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(template.toByteArray()))) {
                var sheet = workbook.getSheet("对插关系表");
                for (int index = 0; index < rows.size(); index++) {
                    var row = sheet.createRow(index + 1);
                    for (int column = 0; column < rows.get(index).length; column++) {
                        row.createCell(column).setCellValue(rows.get(index)[column]);
                    }
                }
                workbook.write(filled);
            }
            return new MockMultipartFile("file", "对插关系导入模板.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", filled.toByteArray());
        }
    }
}
