package com.forcartech.service.vehicle.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.mapper.system.UserMapper;
import com.forcartech.model.dto.vehicle.VehicleModelAddRequest;
import com.forcartech.model.dto.vehicle.VehicleModelQueryRequest;
import com.forcartech.model.dto.vehicle.VehicleModelUpdateRequest;
import com.forcartech.model.entity.User;
import com.forcartech.model.entity.VehicleModel;
import com.forcartech.model.vo.vechicle.VehicleModelVO;
import com.forcartech.service.vehicle.VehicleModelService;
import com.forcartech.mapper.vehicle.VehicleModelMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author damin
 * @description 针对表【vehicle_model(车型表（含品牌、车系、创建人）)】的数据库操作Service实现
 * @createDate 2026-07-16 16:04:19
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VehicleModelServiceImpl extends ServiceImpl<VehicleModelMapper, VehicleModel>
        implements VehicleModelService {
    private final VehicleModelMapper vehicleModelMapper;
    private final UserMapper userMapper;


    @Override
    public List<VehicleModel> listByProjectId(Long projectId) {
        if (ObjectUtil.isEmpty(projectId)) {
            return List.of();
        }
        LambdaQueryWrapper<VehicleModel> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(VehicleModel::getProjectId, projectId);
        return list(queryWrapper);
    }

    @Override
    public Page<VehicleModelVO> listVehicleModel(Long projectId, VehicleModelQueryRequest request) {
        log.info("开始执行获取车型列表接口,projectId={}", projectId);

        //分页查询车型数据
        Page<VehicleModel> page = new Page<>(request.getPageNum(), request.getPageSize());
        QueryWrapper<VehicleModel> queryWrapper = getQueryWrapper(request);
        queryWrapper.lambda().eq(VehicleModel::getProjectId, projectId);
        Page<VehicleModel> vehicleModelPage = vehicleModelMapper.selectPage(page, queryWrapper);
        List<VehicleModel> records = vehicleModelPage.getRecords();
        if (CollUtil.isEmpty(records)) {
            log.warn("获取车型列表信息接口,获取车型列表信息为空,projectId={}", projectId);
            return new Page<>();
        }

        //获取创建人
        Set<Long> userIdList = records.stream().map(VehicleModel::getCreatorId).collect(Collectors.toSet());
        List<User> userList = userMapper.selectByIds(userIdList);
        Map<Long, String> userIdRefUsernameMap = userList.stream()
                .collect(Collectors.toMap(User::getId, User::getUsername, (x1, x2) -> x1));

        List<VehicleModelVO> vehicleModelVOList = records.stream().map(vehicleModel -> {
            VehicleModelVO vehicleModelVO = new VehicleModelVO();
            BeanUtil.copyProperties(vehicleModel, vehicleModelVO);
            vehicleModelVO.setCreator(userIdRefUsernameMap.get(vehicleModel.getCreatorId()));
            return vehicleModelVO;
        }).toList();

        log.info("获取车型列表接口执行成功,projectId={},total={}", projectId, vehicleModelVOList.size());
        Page<VehicleModelVO> result = new Page<>();
        result.setRecords(vehicleModelVOList);
        result.setTotal(vehicleModelPage.getTotal());
        result.setSize(vehicleModelPage.getSize());
        result.setCurrent(vehicleModelPage.getCurrent());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean addVehicleModel(VehicleModelAddRequest request, Long creatorId) {
        log.info("开始执行新增车型接口,projectId={},modelName={},creatorId={}",
                request.getProjectId(), request.getModelName(), creatorId);

        VehicleModel vehicleModel = new VehicleModel();
        vehicleModel.setProjectId(request.getProjectId());
        vehicleModel.setBrandName(request.getBrandName());
        vehicleModel.setSeriesName(request.getSeriesName());
        vehicleModel.setModelName(request.getModelName());
        vehicleModel.setVin(request.getModelCode());
        vehicleModel.setYear(request.getYear());
        vehicleModel.setCreatorId(creatorId);

        try {
            boolean result = save(vehicleModel);
            if (!result) {
                log.error("新增车型接口执行失败,projectId={},modelName={}",
                        request.getProjectId(), request.getModelName());
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "新增车型失败");
            }
            log.info("新增车型接口执行成功,vehicleModelId={},modelName={}",
                    vehicleModel.getId(), vehicleModel.getModelName());
            return true;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("新增车型接口执行失败,projectId={},modelName={}",
                    request.getProjectId(), request.getModelName(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "新增车型失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean updateVehicleModel(VehicleModelUpdateRequest request) {
        log.info("开始执行更新车型接口,id={}", request.getId());

        VehicleModel existingVehicleModel = getById(request.getId());
        if (ObjectUtil.isNull(existingVehicleModel)) {
            log.error("更新车型接口执行失败,车型不存在,id={}", request.getId());
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "车型不存在");
        }

        VehicleModel vehicleModel = new VehicleModel();
        vehicleModel.setId(request.getId());
        if (StrUtil.isNotBlank(request.getBrandName())) {
            vehicleModel.setBrandName(request.getBrandName());
        }
        if (StrUtil.isNotBlank(request.getSeriesName())) {
            vehicleModel.setSeriesName(request.getSeriesName());
        }
        if (StrUtil.isNotBlank(request.getModelName())) {
            vehicleModel.setModelName(request.getModelName());
        }
        if (StrUtil.isNotBlank(request.getModelCode())) {
            vehicleModel.setVin(request.getModelCode());
        }
        if (request.getYear() != null) {
            vehicleModel.setYear(request.getYear());
        }

        try {
            boolean result = updateById(vehicleModel);
            if (!result) {
                log.error("更新车型接口执行失败,id={}", request.getId());
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "更新车型失败");
            }
            log.info("更新车型接口执行成功,id={}", request.getId());
            return true;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("更新车型接口执行失败,id={}", request.getId(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "更新车型失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteVehicleModel(Long id) {
        log.info("开始执行删除车型接口,id={}", id);

        VehicleModel existingVehicleModel = getById(id);
        if (ObjectUtil.isNull(existingVehicleModel)) {
            log.error("删除车型接口执行失败,车型不存在,id={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "车型不存在");
        }

        try {
            boolean result = removeById(id);
            if (!result) {
                log.error("删除车型接口执行失败,id={}", id);
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "删除车型失败");
            }
            log.info("删除车型接口执行成功,id={}", id);
            return true;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("删除车型接口执行失败,id={}", id, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "删除车型失败");
        }
    }

    @Override
    public QueryWrapper<VehicleModel> getQueryWrapper(VehicleModelQueryRequest request) {
        String vin = request.getVin();
        String brandName = request.getBrandName();
        String seriesName = request.getSeriesName();
        String modelName = request.getModelName();
        String sortField = request.getSortField();
        String sortOrder = request.getSortOrder();
        QueryWrapper<VehicleModel> queryWrapper = new QueryWrapper<>();
        queryWrapper.lambda().eq(StrUtil.isNotBlank(vin), VehicleModel::getVin, vin);
        queryWrapper.lambda().like(StrUtil.isNotBlank(brandName), VehicleModel::getBrandName, brandName);
        queryWrapper.lambda().like(StrUtil.isNotBlank(seriesName), VehicleModel::getSeriesName, seriesName);
        queryWrapper.lambda().like(StrUtil.isNotBlank(modelName), VehicleModel::getModelName, modelName);
        queryWrapper.orderBy(StrUtil.isNotBlank(sortField), "ascend".equals(sortOrder), sortField);
        return queryWrapper;
    }

    @Override
    public List<VehicleModelVO> getVehicleModelOption(Long projectId) {
        log.info("开始执行获取车型选项接口,projectId={}", projectId);
        List<VehicleModel> vehicleModels = listByProjectId(projectId);
        if (CollUtil.isEmpty(vehicleModels)) {
            log.warn("获取车型选项为空,projectId={}", projectId);
            return null;
        }
        List<VehicleModelVO> vehicleModelVOList = vehicleModels.stream().map(vehicleModel -> {
            VehicleModelVO vehicleModelVO = new VehicleModelVO();
            BeanUtil.copyProperties(vehicleModel, vehicleModelVO);
            return vehicleModelVO;
        }).toList();
        log.info("获取车型选项接口执行成功,projectId={}", projectId);
        return vehicleModelVOList;
    }
}




