package com.forcartech.service.file;

import com.forcartech.common.constant.RoleConstant;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.exception.GlobalExceptionHandler;
import com.forcartech.common.manager.MinioManager;
import com.forcartech.controller.file.FilePinController;
import com.forcartech.mapper.file.CircuitNodePinFunctionMapper;
import com.forcartech.mapper.file.FileMetadataMapper;
import com.forcartech.mapper.system.UserProjectMapper;
import com.forcartech.model.entity.CircuitNodePinFunction;
import com.forcartech.model.entity.FileMetadata;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.system.UserService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FilePinSaveServiceTest {
    private final FileMetadataMapper metadataMapper = mock(FileMetadataMapper.class);
    private final UserProjectMapper userProjectMapper = mock(UserProjectMapper.class);
    private final MinioManager minioManager = mock(MinioManager.class);
    private final CircuitNodePinFunctionMapper pinMapper = mock(CircuitNodePinFunctionMapper.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final LoginUserVO user = new LoginUserVO();
    private final SimpleTransactionStatus transaction = new SimpleTransactionStatus();

    private FilePinSaveService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() throws Exception {
        user.setId(7L);
        user.setRoleCode(RoleConstant.ROLE_SYSTEM_ADMIN);
        when(metadataMapper.selectById(10L)).thenReturn(metadata());
        when(metadataMapper.selectForUpdate(10L)).thenReturn(metadata());
        byte[] pdf = examplePdf();
        when(minioManager.getFile("source.pdf")).thenAnswer(call -> new ByteArrayInputStream(pdf));
        when(transactionManager.getTransaction(any())).thenReturn(transaction);
        when(pinMapper.insertBatch(anyList())).thenAnswer(call -> ((List<?>) call.getArgument(0)).size());

        var queryService = new FilePinQueryService(metadataMapper, userProjectMapper, minioManager);
        service = new FilePinSaveService(queryService, metadataMapper, pinMapper,
                new TransactionTemplate(transactionManager));
        UserService users = mock(UserService.class);
        when(users.getLoginUser()).thenReturn(user);
        mvc = MockMvcBuilders.standaloneSetup(new FilePinController(queryService, service, users))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void savesThroughTheEndpointAndReplacesOnlyRequestedFileNodesOnRetry() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/file/10/pins/save")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nodeCodes\":[\" d1210b \",\"D1210B\",\"D9999\"]}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.nodeCount").value(2))
                    .andExpect(jsonPath("$.data.savedCount").value(7));
        }

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<CircuitNodePinFunction>> saved = ArgumentCaptor.forClass(List.class);
        verify(pinMapper, times(2)).insertBatch(saved.capture());
        verify(pinMapper, times(2)).deleteByFileAndNodes(10L, List.of("D1210B", "D9999"));
        verify(transactionManager, times(2)).commit(transaction);
        verify(transactionManager, never()).rollback(any());
        List<CircuitNodePinFunction> rows = saved.getAllValues().getFirst();
        for (CircuitNodePinFunction row : rows) {
            assertNotNull(row.getId());
            assertEquals(10L, row.getFileMetadataId());
            assertEquals(20L, row.getProjectId());
            assertEquals(30L, row.getVehicleModelId());
            assertEquals(7L, row.getCreatorId());
        }
        assertEquals(Arrays.asList("01", "01", "1-2", "1-2", "H1", "H1", null),
                rows.stream().map(CircuitNodePinFunction::getPinNumber).toList());
        assertEquals(2, rows.stream().filter(row -> "定义冲突，待复核".equals(row.getStatus())).count());
        assertEquals("未找到节点", rows.getLast().getStatus());
        assertNull(rows.getLast().getPageNumber());
        assertNull(rows.getLast().getDefinition());
        var order = inOrder(metadataMapper, pinMapper);
        order.verify(metadataMapper).selectForUpdate(10L);
        order.verify(pinMapper).deleteByFileAndNodes(10L, List.of("D1210B", "D9999"));
        order.verify(pinMapper).insertBatch(anyList());
    }

    @Test
    void rollsBackReplacementWhenTheDatabaseInsertFails() {
        when(pinMapper.insertBatch(anyList())).thenThrow(new IllegalStateException("database write failed"));

        assertThrows(IllegalStateException.class, () -> service.save(10L, List.of("D1210B"), user));

        verify(pinMapper).deleteByFileAndNodes(10L, List.of("D1210B"));
        verify(transactionManager).rollback(transaction);
        verify(transactionManager, never()).commit(any());
    }

    @Test
    void refusesToReplaceResultsIfThePdfChangesDuringParsing() {
        FileMetadata changed = metadata();
        changed.setStorageKey("replacement.pdf");
        when(metadataMapper.selectForUpdate(10L)).thenReturn(changed);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.save(10L, List.of("D1210B"), user));

        assertEquals(ErrorCode.OPERATION_ERROR.getCode(), error.getCode());
        verifyNoInteractions(pinMapper);
        verify(transactionManager).rollback(transaction);
    }

    @Test
    void rejectsUnauthorisedUsersBeforeReadingOrWritingResults() {
        user.setRoleCode("USER");

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.save(10L, List.of("D1210B"), user));

        assertEquals(ErrorCode.FORBIDDEN_ERROR.getCode(), error.getCode());
        verifyNoInteractions(minioManager, pinMapper, transactionManager);
    }

    @Test
    void leavesSavedRowsIntactWhenPdfDownloadFails() throws Exception {
        when(minioManager.getFile("source.pdf")).thenThrow(new IOException("storage unavailable"));

        assertThrows(BusinessException.class, () -> service.save(10L, List.of("D1210B"), user));

        verifyNoInteractions(pinMapper, transactionManager);
    }

    @Test
    void rejectsAnEmptyNodeListBeforeAccessingTheDatabase() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.save(10L, List.of(" "), user));

        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), error.getCode());
        verifyNoInteractions(metadataMapper, minioManager, pinMapper, transactionManager);
    }

    private FileMetadata metadata() {
        FileMetadata metadata = new FileMetadata();
        metadata.setId(10L);
        metadata.setProjectId(20L);
        metadata.setVehicleModelId(30L);
        metadata.setMimeType(MediaType.APPLICATION_PDF_VALUE);
        metadata.setStorageKey("source.pdf");
        return metadata;
    }

    private byte[] examplePdf() throws IOException {
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            for (int pageIndex = 0; pageIndex < 2; pageIndex++) {
                PDPage page = new PDPage();
                pdf.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(pdf, page)) {
                    stream.addRect(100, 400, 200, 200);
                    stream.stroke();
                    text(stream, "D1210B", 200 - width("D1210B") / 2, 604);
                    pin(stream, "01", pageIndex == 0 ? "SIGNAL" : "OTHER", 580);
                    pin(stream, "H1", "GROUND", 554);
                    pin(stream, "1-2", "RETURN", 528);
                }
            }
            pdf.save(bytes);
            return bytes.toByteArray();
        }
    }

    private void pin(PDPageContentStream stream, String pin, String definition, float y) throws IOException {
        text(stream, pin, 94 - width(pin), y);
        text(stream, pin + " " + definition, 104, y - 2);
    }

    private float width(String value) throws IOException {
        return PDType1Font.HELVETICA.getStringWidth(value) * 8 / 1000;
    }

    private void text(PDPageContentStream stream, String value, float x, float y) throws IOException {
        stream.beginText();
        stream.setFont(PDType1Font.HELVETICA, 8);
        stream.newLineAtOffset(x, y);
        stream.showText(value);
        stream.endText();
    }
}
