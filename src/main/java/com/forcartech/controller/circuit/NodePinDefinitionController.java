package com.forcartech.controller.circuit;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.model.dto.circuit.NodePinDefinitionQueryRequest;
import com.forcartech.model.dto.circuit.NodePinDefinitionSaveRequest;
import com.forcartech.model.vo.circuit.NodePinDefinitionVO;
import com.forcartech.service.circuit.NodePinDefinitionService;
import com.forcartech.service.system.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/circuit/pin-definitions")
@RequiredArgsConstructor
@Tag(name = "NodePinDefinitionController", description = "车型针脚定义管理")
public class NodePinDefinitionController {
    private final NodePinDefinitionService service;
    private final UserService userService;

    @PostMapping("/list")
    @Operation(summary = "分页查询车型已有针脚定义")
    public BaseResponse<Page<NodePinDefinitionVO>> list(@RequestBody NodePinDefinitionQueryRequest request) {
        return ResultUtils.success(service.list(request, userService.getLoginUser()));
    }

    @PostMapping
    @Operation(summary = "手动新增针脚定义")
    public BaseResponse<Boolean> add(@RequestBody NodePinDefinitionSaveRequest request) {
        return ResultUtils.success(service.add(request, userService.getLoginUser()));
    }

    @PutMapping("/{id}")
    @Operation(summary = "修改针脚定义")
    public BaseResponse<Boolean> update(@PathVariable Long id, @RequestBody NodePinDefinitionSaveRequest request) {
        return ResultUtils.success(service.update(id, request, userService.getLoginUser()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除针脚定义")
    public BaseResponse<Boolean> delete(@PathVariable Long id, @RequestParam Long projectId,
                                        @RequestParam Long vehicleModelId) {
        return ResultUtils.success(service.delete(id, projectId, vehicleModelId, userService.getLoginUser()));
    }
}
