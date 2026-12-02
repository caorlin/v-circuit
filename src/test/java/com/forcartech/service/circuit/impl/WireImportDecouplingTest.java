package com.forcartech.service.circuit.impl;

import com.forcartech.common.core.color.WireColorParseResult;
import com.forcartech.common.core.color.WireColorResolver;
import com.forcartech.common.core.color.WireColorStatus;
import com.forcartech.common.util.ExcelUtil;
import com.forcartech.mapper.file.CircuitNodePinFunctionMapper;
import com.forcartech.model.dto.circuit.diagram.CircuitWireTableHeadDTO;
import com.forcartech.model.entity.CircuitDiagram;
import com.forcartech.model.entity.CircuitWires;
import com.forcartech.model.entity.Project;
import com.forcartech.model.entity.VehicleModel;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.CircuitDiagramService;
import com.forcartech.service.circuit.CircuitNodesService;
import com.forcartech.service.circuit.CircuitPinFunctionService;
import com.forcartech.service.circuit.CircuitWiresService;
import com.forcartech.service.project.ProjectService;
import com.forcartech.service.vehicle.VehicleModelService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WireImportDecouplingTest {
    @Mock CircuitDiagramService circuitDiagramService;
    @Mock CircuitWiresService circuitWiresService;
    @Mock CircuitNodesService circuitNodesService;
    @Mock CircuitPinFunctionService circuitPinFunctionService;
    @Mock CircuitNodePinFunctionMapper nodePinFunctionMapper;
    @Mock WireColorResolver wireColorResolver;
    @Mock ProjectService projectService;
    @Mock VehicleModelService vehicleModelService;
    @InjectMocks CircuitServiceImpl service;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void importsCurrentAndLegacyWorkbooksWithoutChangingPinFunctions(boolean legacyDefinition) throws Exception {
        when(circuitDiagramService.getById(3L)).thenReturn(diagram());
        WireColorParseResult color = new WireColorParseResult();
        color.setCode("b");
        color.setStatus(WireColorStatus.MAPPED);
        when(wireColorResolver.resolve("B", 2L)).thenReturn(color);
        when(circuitWiresService.saveBatch(any(Collection.class))).thenReturn(true);
        LoginUserVO user = new LoginUserVO();
        user.setId(4L);

        assertTrue(service.uploadCircuitWires(3L, workbook(legacyDefinition), user));

        ArgumentCaptor<Collection<CircuitWires>> saved = ArgumentCaptor.forClass(Collection.class);
        verify(circuitWiresService).saveBatch(saved.capture());
        CircuitWires wire = saved.getValue().iterator().next();
        assertEquals("W01", wire.getWireNo());
        assertEquals("01", wire.getFromPin());
        assertEquals("1-2", wire.getToPin());
        assertEquals(3L, wire.getDiagramId());
        verify(circuitNodesService).saveBatch(any(Collection.class));
        // 包括历史记录删除在内，接线导入不得触碰任一针脚功能存储。
        verifyNoInteractions(circuitPinFunctionService, nodePinFunctionMapper);
    }

    @Test
    void exportsImportedWiresWithoutLegacyPinFunctionRecords() throws Exception {
        when(circuitDiagramService.getById(3L)).thenReturn(diagram());
        Project project = new Project();
        project.setName("项目");
        when(projectService.getById(1L)).thenReturn(project);
        VehicleModel model = new VehicleModel();
        model.setModelName("车型");
        when(vehicleModelService.getById(2L)).thenReturn(model);
        CircuitWires wire = new CircuitWires();
        wire.setWireNo("W01");
        wire.setFromNode("D1");
        wire.setFromPin("01");
        wire.setToNode("D2");
        wire.setToPin("1-2");
        wire.setCreateTime(LocalDateTime.of(2026, 11, 30, 10, 0));
        when(circuitWiresService.getByDiagramId(3L)).thenReturn(List.of(wire));
        when(circuitPinFunctionService.getByDiagramId(3L)).thenReturn(List.of());
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCircuitWire(3L, response);

        var exported = ExcelUtil.readSheetWithRowNo(new ByteArrayInputStream(response.getContentAsByteArray()),
                "线束接线表", CircuitWireTableHeadDTO.class, CircuitWireTableHeadDTO::setRowNo);
        assertEquals(1, exported.size());
        assertEquals("W01", exported.getFirst().getWireNo());
        assertEquals("01", exported.getFirst().getFromPin());
        assertEquals("1-2", exported.getFirst().getToPin());
        assertEquals(wire.getCreateTime(), exported.getFirst().getCreateTime());
        assertNull(exported.getFirst().getDefinition());
        verifyNoInteractions(nodePinFunctionMapper);
    }

    private CircuitDiagram diagram() {
        CircuitDiagram diagram = new CircuitDiagram();
        diagram.setId(3L);
        diagram.setProjectId(1L);
        diagram.setVehicleModelId(2L);
        diagram.setDiagramName("测试");
        return diagram;
    }

    private MockMultipartFile workbook(boolean legacyDefinition) throws Exception {
        try (var workbook = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("线束接线表");
            var header = sheet.createRow(0);
            String[] headers = {"序号", "线号", "线束名称", "From", "孔位1(From)", "To", "孔位2(To)",
                    "线径", "线色", "导线标准", "模块代码"};
            String[] values = {"1", "W01", "Harness", "D1", "01", "D2", "1-2", "0.5", "B", "FLRY", "Body"};
            var row = sheet.createRow(1);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
                row.createCell(i).setCellValue(values[i]);
            }
            if (legacyDefinition) {
                header.createCell(11).setCellValue("针脚定义");
                row.createCell(11).setCellValue("旧定义也不得同步写入");
            }
            workbook.write(bytes);
            return new MockMultipartFile("file", "wires.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes.toByteArray());
        }
    }
}
