package com.forcartech.service.system;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.forcartech.model.dto.log.LogQueryRequest;
import com.forcartech.model.entity.Log;
import com.forcartech.model.vo.log.LogVO;

/**
 * @author damin
 * @description 针对表【sys_log(系统日志表)】的数据库操作Service
 * @createDate 2026-07-07 11:40:46
 */
public interface LogService extends IService<Log> {

    /**
     * 异步保存操作日志
     *
     * @param sysLog 日志对象
     */
    void asyncSaveLog(Log sysLog);

    /**
     * 查询操作日志列表
     *
     * @param request 查询请求参数
     * @return 日志列表
     */
    Page<LogVO> getLogList(LogQueryRequest request);
}