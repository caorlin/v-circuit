package com.forcartech.service.circuit.impl;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.request.DeleteRequest;
import com.forcartech.model.entity.ApplianceListItem;
import com.forcartech.service.circuit.ApplianceListItemService;
import com.forcartech.mapper.circuit.ApplianceListItemMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * @author damin
 * @description 针对表【circuit_appliance_list_item(电器清单明细表（BOM）)】的数据库操作Service实现
 * @createDate 2026-07-16 14:44:26
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplianceListItemServiceImpl extends ServiceImpl<ApplianceListItemMapper, ApplianceListItem>
        implements ApplianceListItemService {
    private final ApplianceListItemMapper applianceListItemMapper;

    @Override
    public Page<ApplianceListItem> getApplianceListItemPage(Page<ApplianceListItem> page, LambdaQueryWrapper<ApplianceListItem> wrapper) {
        if (ObjectUtil.isNull(page)) {
            return new Page<>();
        }
        return applianceListItemMapper.selectPage(page, wrapper);
    }

    @Override
    public void deleteByApplianceListId(Long applianceListId) {
        if (ObjectUtil.isNull(applianceListId) || applianceListId <= 0) {
            return;
        }

        LambdaQueryWrapper<ApplianceListItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ApplianceListItem::getApplianceListId, applianceListId);
        applianceListItemMapper.delete(wrapper);
    }

    @Override
    public Boolean deleteApplianceListItem(Long id) {
        log.info("开始执行删除电器清单项接口,id={}", id);

        ApplianceListItem listItem = getById(id);
        if (ObjectUtil.isNull(listItem)) {
            log.error("删除电器清单项失败,清单项不存在,id={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "");
        }

        log.info("删除电器清单项成功,id={}", id);
        return removeById(id);
    }

    @Override
    public List<ApplianceListItem> getCircuitApplianceListItems(Long projectId, Long vehicleModelId) {
        LambdaQueryWrapper<ApplianceListItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ApplianceListItem::getProjectId, projectId)
                .eq(ApplianceListItem::getVehicleModelId, vehicleModelId);
        return applianceListItemMapper.selectList(wrapper);
    }

    @Override
    public List<ApplianceListItem> getItemByApplianceIds(Collection<Long> applianceIdList) {
        if (CollectionUtil.isEmpty(applianceIdList)) {
            return List.of();
        }
        LambdaQueryWrapper<ApplianceListItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(ApplianceListItem::getApplianceListId, applianceIdList);
        return applianceListItemMapper.selectList(wrapper);
    }

    @Override
    public List<ApplianceListItem> getByProjectIdAndVehicleModelId(Long projectId, Long vehicleModelId) {
        LambdaQueryWrapper<ApplianceListItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ApplianceListItem::getProjectId, projectId)
                .eq(ApplianceListItem::getVehicleModelId, vehicleModelId);
        return applianceListItemMapper.selectList(wrapper);
    }
}



