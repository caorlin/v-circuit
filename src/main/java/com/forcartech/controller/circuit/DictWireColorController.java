package com.forcartech.controller.circuit;

import cn.hutool.core.util.ObjectUtil;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.model.entity.DictWireColor;
import com.forcartech.model.entity.DictWireColorAlias;
import com.forcartech.service.circuit.DictWireColorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 线色字典维护接口。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 基色 / 别名 维护、解析器刷新、未识别统计与重解析。
 * 字典按车型隔离：vehicleModelId = 0 为通用模板，不传按 0 处理（兼容旧前端）；
 * 列表接口返回「车型行 + 通用模板」合并后的生效视图。
 * 配合 context-path=/api，完整路径前缀为 /api/dict/wire-color/...
 */
@Slf4j
@RestController
@RequestMapping("/dict/wire-color")
@Tag(name = "DictWireColorController", description = "线色字典接口")
@RequiredArgsConstructor
public class DictWireColorController {

    private final DictWireColorService dictWireColorService;

    // ============================ 基色 ============================

    @GetMapping("/base/list")
    @Operation(summary = "基色列表（车型生效视图）")
    public BaseResponse<List<DictWireColor>> listBase(
            @RequestParam(required = false) Boolean enabledOnly,
            @RequestParam(required = false) Long vehicleModelId) {
        return ResultUtils.success(dictWireColorService.listBase(enabledOnly, vehicleModelId));
    }

    @PostMapping("/base/add")
    @Operation(summary = "新增基色")
    public BaseResponse<Boolean> addBase(@RequestBody DictWireColor dto) {
        ThrowUtils.throwIf(ObjectUtil.isNull(dto) || ObjectUtil.isNull(dto.getColorCode()),
                ErrorCode.PARAMS_ERROR, "色码不能为空");
        return ResultUtils.success(dictWireColorService.addBase(dto));
    }

    @PostMapping("/base/update")
    @Operation(summary = "修改基色（含停用：enabled=0）")
    public BaseResponse<Boolean> updateBase(@RequestBody DictWireColor dto) {
        ThrowUtils.throwIf(ObjectUtil.isNull(dto) || ObjectUtil.isNull(dto.getId()),
                ErrorCode.PARAMS_ERROR, "主键不能为空");
        return ResultUtils.success(dictWireColorService.updateBase(dto));
    }

    @PostMapping("/base/disable")
    @Operation(summary = "停用基色")
    public BaseResponse<Boolean> disableBase(@RequestParam Long id) {
        ThrowUtils.throwIf(ObjectUtil.isNull(id), ErrorCode.PARAMS_ERROR, "主键不能为空");
        return ResultUtils.success(dictWireColorService.disableBase(id));
    }

    // ============================ 别名 ============================

    @GetMapping("/alias/list")
    @Operation(summary = "别名列表（车型生效视图，可按基色过滤）")
    public BaseResponse<List<DictWireColorAlias>> listAlias(
            @RequestParam(required = false) String colorCode,
            @RequestParam(required = false) Long vehicleModelId) {
        return ResultUtils.success(dictWireColorService.listAlias(colorCode, vehicleModelId));
    }

    @PostMapping("/alias/add")
    @Operation(summary = "新增别名")
    public BaseResponse<Boolean> addAlias(@RequestBody DictWireColorAlias dto) {
        ThrowUtils.throwIf(ObjectUtil.isNull(dto)
                        || ObjectUtil.isNull(dto.getAlias()) || ObjectUtil.isNull(dto.getColorCode()),
                ErrorCode.PARAMS_ERROR, "别名与指向的色码均不能为空");
        return ResultUtils.success(dictWireColorService.addAlias(dto));
    }

    @PostMapping("/alias/delete")
    @Operation(summary = "删除别名（逻辑删除）")
    public BaseResponse<Boolean> deleteAlias(@RequestBody DeleteRequest request) {
        ThrowUtils.throwIf(ObjectUtil.isNull(request) || ObjectUtil.isNull(request.getId()),
                ErrorCode.PARAMS_ERROR, "主键不能为空");
        return ResultUtils.success(dictWireColorService.deleteAlias(request.getId()));
    }

    // ============================ 解析器 / 统计 / 重解析 ============================

    @PostMapping("/refresh")
    @Operation(summary = "手动刷新解析器内存缓存")
    public BaseResponse<Boolean> refresh() {
        dictWireColorService.refreshResolver();
        return ResultUtils.success(true);
    }

    @GetMapping("/unmapped")
    @Operation(summary = "查询未识别线色的去重原值及出现次数（不限车型时返回全量）")
    public BaseResponse<Map<String, Long>> unmapped(
            @RequestParam(required = false) Long vehicleModelId) {
        return ResultUtils.success(dictWireColorService.unmappedStats(vehicleModelId));
    }

    @PostMapping("/reparse")
    @Operation(summary = "重解析记录（幂等）")
    public BaseResponse<Long> reparse(
            @RequestParam(required = false) Long vehicleModelId,
            @RequestParam(required = false, defaultValue = "false") Boolean full) {
        return ResultUtils.success(dictWireColorService.reparse(vehicleModelId, full));
    }
}
