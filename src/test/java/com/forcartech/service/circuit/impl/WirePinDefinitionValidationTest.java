package com.forcartech.service.circuit.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.forcartech.mapper.file.CircuitNodePinFunctionMapper;
import com.forcartech.model.entity.ApplianceListItem;
import com.forcartech.model.entity.CircuitNodePinFunction;
import com.forcartech.model.entity.DictWireColor;
import com.forcartech.model.enums.WireImportIssueEnum;
import com.forcartech.model.vo.circuit.WireImportIssueVO;
import com.forcartech.service.circuit.ApplianceListItemService;
import com.forcartech.service.circuit.CircuitWiresService;
import com.forcartech.service.circuit.DictWireColorService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WirePinDefinitionValidationTest {
    @Mock CircuitWiresService circuitWiresService;
    @Mock ApplianceListItemService applianceListItemService;
    @Mock DictWireColorService dictWireColorService;
    @Mock CircuitNodePinFunctionMapper nodePinFunctionMapper;
    @InjectMocks CircuitServiceImpl service;

    @BeforeEach
    void setUp() {
        when(circuitWiresService.getByProjectIdAndVehicleModelId(1L, 2L)).thenReturn(List.of());
        when(applianceListItemService.getByProjectIdAndVehicleModelId(1L, 2L))
                .thenReturn(List.of(appliance("D1"), appliance("D2")));
        DictWireColor black = new DictWireColor();
        black.setColorCode("b");
        when(dictWireColorService.listBase(true, 2L)).thenReturn(List.of(black));
    }

    @Test
    void reportsBothMissingEndpointsWithPhysicalExcelRowAndQueryInstructions() throws IOException {
        when(nodePinFunctionMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        List<WireImportIssueVO> issues = service.validCircuitWires(1L, 2L, excel("D1", "H1", "D2", "1-2"));

        assertEquals(2, issues.size());
        assertEquals(List.of("孔位1(From)", "孔位2(To)"), issues.stream().map(WireImportIssueVO::getColumn).toList());
        assertEquals(List.of("D1 / H1", "D2 / 1-2"), issues.stream().map(WireImportIssueVO::getValue).toList());
        for (WireImportIssueVO issue : issues) {
            assertEquals(4, issue.getRowNo());
            assertEquals(WireImportIssueEnum.WIRE_PIN_DEFINITION_NOT_FOUND, issue.getCode());
            assertTrue(issue.getMessage().contains("针脚查询"));
            assertTrue(issue.getMessage().contains("保存"));
        }

        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "test"),
                CircuitNodePinFunction.class);
        ArgumentCaptor<Wrapper<CircuitNodePinFunction>> query = ArgumentCaptor.forClass(Wrapper.class);
        verify(nodePinFunctionMapper).selectList(query.capture());
        LambdaQueryWrapper<CircuitNodePinFunction> wrapper = (LambdaQueryWrapper<CircuitNodePinFunction>) query.getValue();
        String sql = wrapper.getSqlSegment();
        assertTrue(sql.contains("project_id"));
        assertTrue(sql.contains("vehicle_model_id"));
        assertTrue(sql.contains("status"));
        assertTrue(wrapper.getParamNameValuePairs().values().containsAll(List.of(1L, 2L, "已找到")));
    }

    @Test
    void acceptsSavedDefinitionsAndCrossPageDuplicatesForCompletePinIdentifiers() throws IOException {
        when(nodePinFunctionMapper.selectList(any(Wrapper.class))).thenReturn(List.of(
                definition("D1", "H1", "SIGNAL"), definition("D1", "H1", "SIGNAL"),
                definition("D2", "1-2", "GROUND")));

        assertTrue(service.validCircuitWires(1L, 2L, excel("D1", "H1", "D2", "1-2")).isEmpty());
    }

    @Test
    void requiresNonBlankDefinitionAndPreservesLeadingZeroInPinNumber() throws IOException {
        when(nodePinFunctionMapper.selectList(any(Wrapper.class))).thenReturn(List.of(
                definition("D1", "1", "SIGNAL"), definition("D1", "01", "  "),
                definition("D2", "2", "GROUND")));

        List<WireImportIssueVO> issues = service.validCircuitWires(1L, 2L, excel("D1", "01", "D2", "2"));

        assertEquals(1, issues.size());
        assertEquals("D1 / 01", issues.getFirst().getValue());
        assertEquals(WireImportIssueEnum.WIRE_PIN_DEFINITION_NOT_FOUND, issues.getFirst().getCode());
    }

    @Test
    void skipsSpliceEndpointsAndContinuesCheckingNumericPinLimits() throws IOException {
        when(nodePinFunctionMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(definition("D2", "11", "POWER")));

        List<WireImportIssueVO> issues = service.validCircuitWires(1L, 2L, excel("SP_TEST", "A", "D2", "11"));

        assertEquals(1, issues.size());
        assertEquals(WireImportIssueEnum.WIRE_PIN_COUNT_EXCEEDED, issues.getFirst().getCode());
    }

    @Test
    void skipsTheDefinitionQueryWhenBothEndpointsAreSplices() throws IOException {
        assertTrue(service.validCircuitWires(1L, 2L, excel("SP_A", "A", "SP_B", "1-2")).isEmpty());
        verify(nodePinFunctionMapper, never()).selectList(any(Wrapper.class));
    }

    private ApplianceListItem appliance(String nodeCode) {
        ApplianceListItem item = new ApplianceListItem();
        item.setDrawingNo(nodeCode);
        item.setPinCount("10");
        return item;
    }

    private CircuitNodePinFunction definition(String nodeCode, String pinNumber, String definition) {
        CircuitNodePinFunction item = new CircuitNodePinFunction();
        item.setNodeCode(nodeCode);
        item.setPinNumber(pinNumber);
        item.setDefinition(definition);
        return item;
    }

    private MockMultipartFile excel(String from, String fromPin, String to, String toPin) throws IOException {
        try (var workbook = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("线束接线表");
            var header = sheet.createRow(0);
            String[] headers = {"序号", "线号", "线束名称", "From", "孔位1(From)", "To", "孔位2(To)", "线径", "线色"};
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            var row = sheet.createRow(3);
            row.createCell(0).setCellValue(1);
            row.createCell(1).setCellValue("W01");
            row.createCell(2).setCellValue("Harness");
            row.createCell(3).setCellValue(from);
            row.createCell(4).setCellValue(fromPin);
            row.createCell(5).setCellValue(to);
            row.createCell(6).setCellValue(toPin);
            row.createCell(7).setCellValue(0.5);
            row.createCell(8).setCellValue("B");
            workbook.write(bytes);
            return new MockMultipartFile("file", "wires.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes.toByteArray());
        }
    }
}
