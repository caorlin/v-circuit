package com.forcartech.controller.circuit;

import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.exception.GlobalExceptionHandler;
import com.forcartech.common.manager.SseEmitterManager;
import com.forcartech.common.util.ExcelUtil;
import com.forcartech.model.dto.circuit.diagram.CircuitWireTableHeadDTO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.CircuitService;
import com.forcartech.service.system.UserService;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CircuitWireTemplateTest {
    private final UserService users = mock(UserService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(users.getLoginUser()).thenReturn(new LoginUserVO());
        mvc = MockMvcBuilders.standaloneSetup(new CircuitController(mock(CircuitService.class), users,
                        mock(SseEmitterManager.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void downloadsAnEmptyElevenColumnTemplateWithTextPinColumns() throws Exception {
        byte[] bytes = download();
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertEquals(1, workbook.getNumberOfSheets());
            var sheet = workbook.getSheet("线束接线表");
            assertEquals(1, sheet.getPhysicalNumberOfRows());
            var header = sheet.getRow(0);
            assertEquals(11, header.getLastCellNum());
            assertEquals(List.of("序号", "线号", "线束名称", "From", "孔位1(From)", "To", "孔位2(To)",
                            "线径", "线色", "导线标准", "模块代码"),
                    java.util.stream.StreamSupport.stream(header.spliterator(), false)
                            .map(cell -> cell.getStringCellValue()).toList());
            assertEquals("@", sheet.getColumnStyle(4).getDataFormatString());
            assertEquals("@", sheet.getColumnStyle(6).getDataFormatString());
        }
    }

    @Test
    void importsFilledTemplateWithoutPinDefinitionOrTimestampColumns() throws Exception {
        byte[] bytes = download();
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes));
             var filled = new ByteArrayOutputStream()) {
            var sheet = workbook.getSheet("线束接线表");
            var row = sheet.createRow(1);
            String[] values = {"1", "W001", "Harness", "D1210B", "01", "D1900B", "1-2", "0.5", "B", "FLRY", "Body"};
            for (int index = 0; index < values.length; index++) {
                row.createCell(index, CellType.STRING).setCellValue(values[index]);
            }
            workbook.write(filled);
            var rows = ExcelUtil.readSheetWithRowNo(new ByteArrayInputStream(filled.toByteArray()),
                    "线束接线表", CircuitWireTableHeadDTO.class, CircuitWireTableHeadDTO::setRowNo);
            assertEquals(1, rows.size());
            var imported = rows.getFirst();
            assertEquals(2, imported.getRowNo());
            assertEquals("01", imported.getFromPin());
            assertEquals("1-2", imported.getToPin());
            assertEquals(new BigDecimal("0.5"), imported.getWireDiameter());
            assertEquals("Body", imported.getModuleCode());
            assertNull(imported.getDefinition());
            assertNull(imported.getCreateTime());
            assertNull(imported.getUpdateTime());
        }
    }

    @Test
    void requiresLoginBeforeReturningTheWorkbook() throws Exception {
        when(users.getLoginUser()).thenThrow(new BusinessException(ErrorCode.NOT_LOGIN_ERROR));
        mvc.perform(get("/circuit/wires/template"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(jsonPath("$.code").value(ErrorCode.NOT_LOGIN_ERROR.getCode()));
    }

    private byte[] download() throws Exception {
        return mvc.perform(get("/circuit/wires/template"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment;filename="
                        + URLEncoder.encode("线束接线导入模板.xlsx", StandardCharsets.UTF_8)))
                .andReturn().getResponse().getContentAsByteArray();
    }
}
