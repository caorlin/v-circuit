package com.forcartech.service.circuit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.model.entity.ApplianceListItem;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.Collection;
import java.util.List;

/**
 * @author damin
 * @description 针对表【circuit_appliance_list_item(电器清单明细表（BOM）)】的数据库操作Service
 * @createDate 2026-07-16 14:44:26
 */
public interface ApplianceListItemService extends IService<ApplianceListItem> {

    /**
     * 获取清单详情分页数据
     *
     * @param page    分页数据
     * @param wrapper 查询条件
     * @return 清单详情分页数据
     */
    Page<ApplianceListItem> getApplianceListItemPage(Page<ApplianceListItem> page, LambdaQueryWrapper<ApplianceListItem> wrapper);

    /**
     * 根据清单id删除清单详情信息
     *
     * @param applianceListId 清单id
     */
    void deleteByApplianceListId(Long applianceListId);

    /**
     * 删除电器清单项
     *
     * @param id id
     * @return 结果
     */
    Boolean deleteApplianceListItem(Long id);

    /**
     * 根据项目id和车辆模型id获取电器清单项
     *
     * @param projectId      项目id
     * @param vehicleModelId 车辆模型id
     * @return 电器清单项
     */
    List<ApplianceListItem> getCircuitApplianceListItems(Long projectId, Long vehicleModelId);

    /**
     * 根据电器id列表获取电器清单项
     *
     * @param applianceIdList 电器id列表
     * @return 电器清单项
     */
    List<ApplianceListItem> getItemByApplianceIds(Collection<Long> applianceIdList);

    /**
     * 根据项目id、车辆模型id和节点编号列表获取电器清单项
     *
     * @param projectId      项目id
     * @param vehicleModelId 车辆模型id
     * @return 电器清单项
     */
    List<ApplianceListItem> getByProjectIdAndVehicleModelId(Long projectId, Long vehicleModelId);
}
