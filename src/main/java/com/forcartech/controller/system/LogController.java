package com.forcartech.controller.system;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.common.response.BaseResponse;
import com.forcartech.common.util.ResultUtils;
import com.forcartech.model.dto.log.LogQueryRequest;
import com.forcartech.model.vo.log.LogVO;
import com.forcartech.service.system.LogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author zyj
 * @date 2026/7/7 14:03
 * @description 日志接口
 **/
@RestController
@RequestMapping("/log")
@RequiredArgsConstructor
@Tag(name = "LogController", description = "日志接口")
public class LogController {
    private final LogService logService;

    @PostMapping("/list")
    @Operation(summary = "获取操作日志列表")
    public BaseResponse<Page<LogVO>> getLogList(@RequestBody LogQueryRequest request) {
        return ResultUtils.success(logService.getLogList(request));
    }
}
