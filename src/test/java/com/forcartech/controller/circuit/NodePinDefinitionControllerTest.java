package com.forcartech.controller.circuit;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.constant.RoleConstant;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.exception.GlobalExceptionHandler;
import com.forcartech.mapper.file.CircuitNodePinFunctionMapper;
import com.forcartech.mapper.file.FileMetadataMapper;
import com.forcartech.mapper.system.UserProjectMapper;
import com.forcartech.model.entity.CircuitNodePinFunction;
import com.forcartech.model.entity.FileMetadata;
import com.forcartech.model.entity.VehicleModel;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.NodePinDefinitionService;
import com.forcartech.service.system.UserService;
import com.forcartech.service.vehicle.VehicleModelService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class NodePinDefinitionControllerTest {
    private final CircuitNodePinFunctionMapper mapper = mock(CircuitNodePinFunctionMapper.class);
    private final UserProjectMapper memberships = mock(UserProjectMapper.class);
    private final VehicleModelService models = mock(VehicleModelService.class);
    private final FileMetadataMapper files = mock(FileMetadataMapper.class);
    private final LoginUserVO user = new LoginUserVO();
    private MockMvc mvc;

    private static final String INPUT = """
            {"projectId":"20","vehicleModelId":"30","nodeCode":" d1210b ",
             "pinNumber":" 01 ","componentName":" Fuel Lock ","definition":" SIGNAL "}
            """;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "test"),
                CircuitNodePinFunction.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "files"), FileMetadata.class);
        user.setId(7L);
        user.setRoleCode(RoleConstant.ROLE_SYSTEM_ADMIN);
        VehicleModel model = new VehicleModel();
        model.setId(30L);
        model.setProjectId(20L);
        when(models.getById(30L)).thenReturn(model);
        UserService users = mock(UserService.class);
        when(users.getLoginUser()).thenReturn(user);
        mvc = MockMvcBuilders.standaloneSetup(new NodePinDefinitionController(
                        new NodePinDefinitionService(mapper, memberships, models, files), users))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void listsCurrentVehicleWithExactNodeAndFuzzyDefinitionFilters() throws Exception {
        when(files.selectList(any(Wrapper.class))).thenReturn(List.of(sourceFile()));
        when(mapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(call -> {
            Page<CircuitNodePinFunction> page = call.getArgument(0);
            page.setRecords(List.of(record()));
            page.setTotal(1);
            return page;
        });
        mvc.perform(post("/circuit/pin-definitions/list").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"projectId":20,"vehicleModelId":30,"nodeCode":" d1210b ",
                                 "definition":" CAN ","pageNum":2,"pageSize":10}
                                """))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.current").value(2))
                .andExpect(jsonPath("$.data.records[0].nodeCode").value("D1210B"))
                .andExpect(jsonPath("$.data.records[0].sourceFileName").value("整车电气原理图.pdf"))
                .andExpect(jsonPath("$.data.records[0].pageNumber").value(28));
        ArgumentCaptor<Wrapper<CircuitNodePinFunction>> query = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectPage(any(Page.class), query.capture());
        var wrapper = (LambdaQueryWrapper<CircuitNodePinFunction>) query.getValue();
        String sql = wrapper.getSqlSegment();
        assertTrue(sql.contains("project_id"));
        assertTrue(sql.contains("vehicle_model_id"));
        assertTrue(sql.contains("node_code ="));
        assertTrue(sql.contains("definition LIKE"));
        assertTrue(wrapper.getParamNameValuePairs().values().containsAll(List.of(20L, 30L, "D1210B", "%CAN%")));
    }

    @Test
    void fetchesNamesOnceForRepeatedSourceFilesAndKeepsUnavailableSourcesEmpty() throws Exception {
        var missing = record();
        missing.setId(101L);
        missing.setFileMetadataId(11L);
        when(files.selectList(any(Wrapper.class))).thenReturn(List.of(sourceFile()));
        when(mapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(call -> {
            Page<CircuitNodePinFunction> page = call.getArgument(0);
            page.setRecords(List.of(record(), record(), missing));
            page.setTotal(3);
            return page;
        });
        mvc.perform(post("/circuit/pin-definitions/list").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":20,\"vehicleModelId\":30}"))
                .andExpect(jsonPath("$.data.records[0].sourceFileName").value("整车电气原理图.pdf"))
                .andExpect(jsonPath("$.data.records[1].sourceFileName").value("整车电气原理图.pdf"))
                .andExpect(jsonPath("$.data.records[2].sourceFileName").isEmpty());
        ArgumentCaptor<Wrapper<FileMetadata>> query = ArgumentCaptor.forClass(Wrapper.class);
        verify(files).selectList(query.capture());
        var wrapper = (LambdaQueryWrapper<FileMetadata>) query.getValue();
        assertTrue(wrapper.getSqlSegment().contains("project_id"));
        assertTrue(wrapper.getSqlSegment().contains("vehicle_model_id"));
        assertEquals(4, wrapper.getParamNameValuePairs().size());
        assertTrue(wrapper.getParamNameValuePairs().values().containsAll(List.of(20L, 30L, 10L, 11L)));
    }

    @Test
    void skipsFileLookupForManualRecords() throws Exception {
        var manual = record();
        manual.setFileMetadataId(null);
        manual.setPageNumber(null);
        when(mapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(call -> {
            Page<CircuitNodePinFunction> page = call.getArgument(0);
            page.setRecords(List.of(manual));
            page.setTotal(1);
            return page;
        });
        mvc.perform(post("/circuit/pin-definitions/list").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":20,\"vehicleModelId\":30}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.records[0].sourceFileName").isEmpty());
        verifyNoInteractions(files);
    }

    @Test
    void addsManualDefinitionWithNoPdfAndPreservesLeadingZero() throws Exception {
        when(mapper.insert(any(CircuitNodePinFunction.class))).thenReturn(1);
        mvc.perform(post("/circuit/pin-definitions").contentType(MediaType.APPLICATION_JSON).content(INPUT))
                .andExpect(jsonPath("$.data").value(true));
        ArgumentCaptor<CircuitNodePinFunction> saved = ArgumentCaptor.forClass(CircuitNodePinFunction.class);
        verify(mapper).insert(saved.capture());
        var row = saved.getValue();
        assertEquals("D1210B", row.getNodeCode());
        assertEquals("01", row.getPinNumber());
        assertEquals("SIGNAL", row.getDefinition());
        assertEquals("已找到", row.getStatus());
        assertEquals(20L, row.getProjectId());
        assertEquals(30L, row.getVehicleModelId());
        assertEquals(7L, row.getCreatorId());
        assertNull(row.getFileMetadataId());
        assertNotNull(row.getUpdateTime());
    }

    @Test
    void editsBusinessFieldsAndRetainsOriginalPdfProvenance() throws Exception {
        when(mapper.selectById(100L)).thenReturn(record());
        when(mapper.updateById(any(CircuitNodePinFunction.class))).thenReturn(1);
        mvc.perform(put("/circuit/pin-definitions/100").contentType(MediaType.APPLICATION_JSON).content(INPUT))
                .andExpect(jsonPath("$.data").value(true));
        ArgumentCaptor<CircuitNodePinFunction> saved = ArgumentCaptor.forClass(CircuitNodePinFunction.class);
        verify(mapper).updateById(saved.capture());
        assertEquals(10L, saved.getValue().getFileMetadataId());
        assertEquals(28, saved.getValue().getPageNumber());
        assertEquals(9L, saved.getValue().getCreatorId());
        assertEquals("SIGNAL", saved.getValue().getDefinition());
    }

    @Test
    void deletesOnlyTheRecordWithinTheRequestedScope() throws Exception {
        when(mapper.delete(any(Wrapper.class))).thenReturn(1);
        mvc.perform(delete("/circuit/pin-definitions/100").param("projectId", "20").param("vehicleModelId", "30"))
                .andExpect(jsonPath("$.data").value(true));
        ArgumentCaptor<Wrapper<CircuitNodePinFunction>> query = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).delete(query.capture());
        var wrapper = (LambdaQueryWrapper<CircuitNodePinFunction>) query.getValue();
        wrapper.getSqlSegment();
        assertTrue(wrapper.getParamNameValuePairs().values().containsAll(List.of(20L, 30L, 100L)));
    }

    @Test
    void refusesToEditAnotherVehiclesRecord() throws Exception {
        var other = record();
        other.setVehicleModelId(31L);
        when(mapper.selectById(100L)).thenReturn(other);
        mvc.perform(put("/circuit/pin-definitions/100").contentType(MediaType.APPLICATION_JSON).content(INPUT))
                .andExpect(jsonPath("$.code").value(ErrorCode.NOT_FOUND_ERROR.getCode()));
        verify(mapper, never()).updateById(any(CircuitNodePinFunction.class));
    }

    @Test
    void rejectsProjectAccessBeforeQueryingDefinitions() throws Exception {
        user.setRoleCode("USER");
        mvc.perform(post("/circuit/pin-definitions/list").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":20,\"vehicleModelId\":30}"))
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN_ERROR.getCode()));
        verifyNoInteractions(mapper);
    }

    @Test
    void rejectsVehicleThatBelongsToAnotherProject() throws Exception {
        VehicleModel other = new VehicleModel();
        other.setProjectId(21L);
        when(models.getById(30L)).thenReturn(other);
        mvc.perform(post("/circuit/pin-definitions").contentType(MediaType.APPLICATION_JSON).content(INPUT))
                .andExpect(jsonPath("$.code").value(ErrorCode.NOT_FOUND_ERROR.getCode()));
        verifyNoInteractions(mapper);
    }

    @Test
    void rejectsBlankDefinitionsBeforeWriting() throws Exception {
        mvc.perform(post("/circuit/pin-definitions").contentType(MediaType.APPLICATION_JSON)
                        .content(INPUT.replace(" SIGNAL ", "   ")))
                .andExpect(jsonPath("$.code").value(ErrorCode.PARAMS_ERROR.getCode()));
        verifyNoInteractions(mapper);
    }

    private FileMetadata sourceFile() {
        var file = new FileMetadata();
        file.setId(10L);
        file.setOriginalName("整车电气原理图.pdf");
        return file;
    }

    private CircuitNodePinFunction record() {
        var record = new CircuitNodePinFunction();
        record.setId(100L);
        record.setProjectId(20L);
        record.setVehicleModelId(30L);
        record.setFileMetadataId(10L);
        record.setPageNumber(28);
        record.setCreatorId(9L);
        record.setNodeCode("D1210B");
        record.setPinNumber("01");
        record.setDefinition("OLD");
        return record;
    }
}
