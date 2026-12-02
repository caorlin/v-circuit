package com.forcartech.controller.circuit;

import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.exception.GlobalExceptionHandler;
import com.forcartech.common.manager.SseEmitterManager;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.CircuitService;
import com.forcartech.service.system.UserService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CircuitDockingTemplateTest {
    private final UserService users = mock(UserService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(users.getLoginUser()).thenReturn(new LoginUserVO());
        mvc = MockMvcBuilders.standaloneSetup(new CircuitController(mock(CircuitService.class), users,
                        mock(SseEmitterManager.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void downloadsFiveColumnTemplateWithTextIdentifiersAndFixedSymbolValidation() throws Exception {
        byte[] bytes = mvc.perform(get("/circuit/docking/plugin/template"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment;filename="
                        + URLEncoder.encode("对插关系导入模板.xlsx", StandardCharsets.UTF_8)))
                .andReturn().getResponse().getContentAsByteArray();
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertEquals(1, workbook.getNumberOfSheets());
            var sheet = workbook.getSheet("对插关系表");
            assertNotNull(sheet);
            assertEquals(1, sheet.getPhysicalNumberOfRows());
            assertEquals(List.of("线束名称A", "插件A", "连接符", "线束名称B", "插件B"),
                    StreamSupport.stream(sheet.getRow(0).spliterator(), false)
                            .map(cell -> cell.getStringCellValue()).toList());
            assertEquals("@", sheet.getColumnStyle(1).getDataFormatString());
            assertEquals("@", sheet.getColumnStyle(4).getDataFormatString());
            var validation = sheet.getDataValidations().getFirst();
            assertArrayEquals(new String[]{"《"}, validation.getValidationConstraint().getExplicitListValues());
            assertTrue(validation.getEmptyCellAllowed());
            assertEquals(2, validation.getRegions().getCellRangeAddress(0).getFirstColumn());
            assertEquals(1, validation.getRegions().getCellRangeAddress(0).getFirstRow());
        }
    }

    @Test
    void requiresLoginBeforeReturningAnAttachment() throws Exception {
        when(users.getLoginUser()).thenThrow(new BusinessException(ErrorCode.NOT_LOGIN_ERROR));
        mvc.perform(get("/circuit/docking/plugin/template"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(jsonPath("$.code").value(ErrorCode.NOT_LOGIN_ERROR.getCode()));
    }
}
