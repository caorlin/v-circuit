package com.forcartech.service.vehicle;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.model.dto.vehicle.VehicleModelQueryRequest;
import com.forcartech.model.entity.VehicleModel;
import com.baomidou.mybatisplus.extension.service.IService;
import com.forcartech.model.dto.vehicle.VehicleModelAddRequest;
import com.forcartech.model.dto.vehicle.VehicleModelUpdateRequest;
import com.forcartech.model.vo.vechicle.VehicleModelVO;

import java.util.List;

/**
 * @author damin
 * @description 针对表【vehicle_model(车型表（含品牌、车系、创建人）)】的数据库操作Service
 * @createDate 2026-07-16 16:04:19
 */
public interface VehicleModelService extends IService<VehicleModel> {

    /**
     * 根据项目ID查询车型列表
     *
     * @param projectId 项目ID
     * @return 车型列表
     */
    List<VehicleModel> listByProjectId(Long projectId);

    /**
     * 根据项目ID获取车型列表
     *
     * @param projectId 项目ID
     * @param request   车型查询请求参数
     * @return 车型列表
     */
    Page<VehicleModelVO> listVehicleModel(Long projectId, VehicleModelQueryRequest request);

    /**
     * 新增车型
     *
     * @param request   新增车型请求参数
     * @param creatorId 创建者id
     * @return 是否成功
     */
    Boolean addVehicleModel(VehicleModelAddRequest request, Long creatorId);

    /**
     * 更新车型
     *
     * @param request 更新车型请求参数
     * @return 是否成功
     */
    Boolean updateVehicleModel(VehicleModelUpdateRequest request);

    /**
     * 删除车型
     *
     * @param id 车型id
     * @return 是否成功
     */
    Boolean deleteVehicleModel(Long id);

    /**
     * 获取查询条件
     *
     * @param request 查询条件
     * @return 查询条件
     */
    QueryWrapper<VehicleModel> getQueryWrapper(VehicleModelQueryRequest request);

    /**
     * 根据项目ID获取车型选项
     *
     * @param projectId 项目ID
     * @return 车型选项
     */
    List<VehicleModelVO> getVehicleModelOption(Long projectId);
}
