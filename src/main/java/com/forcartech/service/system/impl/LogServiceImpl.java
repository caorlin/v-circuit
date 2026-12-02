package com.forcartech.service.system.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.mapper.log.LogMapper;
import com.forcartech.mapper.system.UserMapper;
import com.forcartech.model.dto.log.LogQueryRequest;
import com.forcartech.model.entity.Log;
import com.forcartech.model.entity.User;
import com.forcartech.model.vo.log.LogVO;
import com.forcartech.service.system.LogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author damin
 * @description 针对表【sys_log(系统日志表)】的数据库操作Service实现
 * @createDate 2026-07-07 11:40:46
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogServiceImpl extends ServiceImpl<LogMapper, Log>
        implements LogService {
    private final UserMapper userMapper;

    @Override
    @Async("taskExecutor")
    public void asyncSaveLog(Log sysLog) {
        if (ObjectUtil.isNull(sysLog)) {
            return;
        }
        try {
            save(sysLog);
            log.info("保存日志成功,methodName={}", sysLog.getMethodName());
        } catch (Exception e) {
            log.error("保存日志失败,methodName={}", sysLog.getMethodName());
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }
    }

    @Override
    public Page<LogVO> getLogList(LogQueryRequest request) {
        log.info("开始执行获取操作日志列表接口");

        int pageNum = request.getPageNum();
        Integer pageSize = request.getPageSize();
        String sortField = request.getSortField();
        String sortOrder = request.getSortOrder();

        try {
            QueryWrapper<Log> wrapper = new QueryWrapper<>();

            // 根据用户名模糊查询用户ID
            String username = request.getUsername();
            if (StrUtil.isNotBlank(username)) {
                QueryWrapper<User> userWrapper = new QueryWrapper<>();
                userWrapper.like("username", username);
                List<User> userList = userMapper.selectList(userWrapper);
                if (CollUtil.isEmpty(userList)) {
                    wrapper.eq("id", -1L);
                } else {
                    Set<Long> userIds = userList.stream()
                            .map(User::getId)
                            .collect(Collectors.toSet());
                    wrapper.in("user_id", userIds);
                }
            }

            // 排序
            wrapper.orderBy(StrUtil.isNotBlank(sortField), "ascend".equals(sortOrder), sortField);

            // 分页查询
            Page<Log> page = new Page<>(pageNum, pageSize);
            Page<Log> logPage = this.baseMapper.selectPage(page, wrapper);
            List<Log> logRecords = logPage.getRecords();

            // 批量查询用户信息
            final Map<Long, String> userMap = buildUserMap(logRecords);

            // 组装结果
            List<LogVO> logVOList = logRecords.stream().map(log -> {
                LogVO vo = new LogVO();
                BeanUtil.copyProperties(log, vo);
                if (log.getUserId() != null) {
                    vo.setUsername(userMap.getOrDefault(log.getUserId(), ""));
                }
                return vo;
            }).toList();

            Page<LogVO> result = new Page<>();
            result.setRecords(logVOList);
            result.setTotal(logPage.getTotal());
            result.setCurrent(logPage.getCurrent());
            result.setSize(logPage.getSize());

            log.info("执行获取操作日志列表成功,resultSize={}", logVOList.size());
            return result;
        } catch (Exception e) {
            log.error("执行获取操作日志列表失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "操作失败");
        }
    }

    /**
     * 批量查询用户信息，构建 userId -> username 映射
     *
     * @param logRecords 日志记录列表
     * @return 用户ID到用户名的映射
     */
    private Map<Long, String> buildUserMap(List<Log> logRecords) {
        Set<Long> userIds = logRecords.stream()
                .map(Log::getUserId)
                .filter(ObjectUtil::isNotNull)
                .collect(Collectors.toSet());
        if (CollUtil.isEmpty(userIds)) {
            return Map.of();
        }
        List<User> userList = userMapper.selectByIds(userIds);
        return userList.stream()
                .collect(Collectors.toMap(User::getId, User::getUsername));
    }
}