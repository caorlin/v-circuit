package com.forcartech.service.circuit.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.IoUtil;
import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.manager.MinioManager;
import com.forcartech.common.util.ExcelUtil;
import com.forcartech.mapper.project.ProjectMapper;
import com.forcartech.mapper.system.UserMapper;
import com.forcartech.mapper.vehicle.VehicleModelMapper;
import com.forcartech.model.dto.circuit.ApplianceListUpdateRequest;
import com.forcartech.model.dto.circuit.ApplianceListRequest;
import com.forcartech.model.dto.circuit.ApplianceListTableHeader;
import com.forcartech.model.entity.*;
import com.forcartech.model.enums.CircuitNodeTypeEnum;
import com.forcartech.model.vo.circuit.ApplianceListVO;
import com.forcartech.model.vo.circuit.ApplianceListItemVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.ApplianceListItemService;
import com.forcartech.service.circuit.ApplianceListService;
import com.forcartech.mapper.circuit.ApplianceListMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author damin
 * @description 针对表【circuit_appliance_list(电器模块定义表)】的数据库操作Service实现
 * @createDate 2026-07-16 11:33:53
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplianceListServiceImpl extends ServiceImpl<ApplianceListMapper, ApplianceList>
        implements ApplianceListService {
    private final ApplianceListItemService applianceListItemService;
    private final ProjectMapper projectMapper;
    private final VehicleModelMapper vehicleModelMapper;
    private final ApplianceListMapper applianceListMapper;
    private final UserMapper userMapper;
    private final MinioManager minioManager;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean uploadApplianceList(MultipartFile file, Long projectId, Long vehicleModelId, LoginUserVO loginUser) {
        log.info("开始执行上传并保存电器清单接口,projectId={},vehicleModelId={},userId={}", projectId, vehicleModelId, loginUser.getId());

        Project project = projectMapper.selectById(projectId);
        if (ObjectUtil.isNull(project)) {
            log.error("执行上传并保存电器清单接口失败,不存在的项目,username={},projectId={},vehicleModelId={}", loginUser.getUsername(), projectId, vehicleModelId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "项目不存在");
        }

        VehicleModel vehicleModel = vehicleModelMapper.selectById(vehicleModelId);
        if (ObjectUtil.isNull(vehicleModel)) {
            log.error("执行上传并保存电器清单接口失败,车型不存在,username={},projectId={},vehicleModelId={}", loginUser.getUsername(), projectId, vehicleModelId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "车型不存在");
        }

        try {
            //获取文件sheet对应的数据
            Map<String, List<ApplianceListTableHeader>> sheetNameRefDataMap = ExcelUtil.readAllSheets(file.getInputStream(), ApplianceListTableHeader.class);
            //保存模块详细
            Set<String> sheetNameList = sheetNameRefDataMap.keySet();
            List<ApplianceList> applianceLists = sheetNameList.stream().map(sheetName -> {
                ApplianceList applianceList = new ApplianceList();
                applianceList.setApplianceListName(sheetName);
                applianceList.setProjectId(projectId);
                applianceList.setVehicleModelId(vehicleModelId);
                applianceList.setCreatorId(loginUser.getId());
                return applianceList;
            }).toList();
            saveBatch(applianceLists);

            log.info("上传并保存电器清单接口，成功保存清单模块,开始保存清单详情,projectId={},vehicleModelId={},userId={}", projectId, vehicleModelId, loginUser.getId());

            //保存模块详情详细
            List<ApplianceListItem> applianceListItems = new ArrayList<>();
            for (ApplianceList applianceList : applianceLists) {
                String moduleName = applianceList.getApplianceListName();
                List<ApplianceListTableHeader> circuitApplianceListItem = sheetNameRefDataMap.get(moduleName);
                List<ApplianceListItem> listItems = circuitApplianceListItem.stream()
                        .map(item -> {
                            if (ObjectUtil.isNull(item)) {
                                return null;
                            }
                            ApplianceListItem listItem = new ApplianceListItem();
                            BeanUtil.copyProperties(item, listItem);
                            listItem.setProjectId(projectId);
                            listItem.setVehicleModelId(vehicleModelId);
                            listItem.setApplianceListId(applianceList.getId());
                            listItem.setCreatorId(loginUser.getId());

                            if ("删除".equals(item.getExplanation())) {
                                listItem.setIsDelete(1);
                            }

                            return listItem;
                        }).toList();
                applianceListItems.addAll(listItems);
            }
            applianceListItemService.saveBatch(applianceListItems.stream().filter(ObjectUtil::isNotNull).toList());

            log.info("上传并保存电器清单成功,projectId={},vehicleModelId={},userId={}", projectId, vehicleModelId, loginUser.getId());
            return true;
        } catch (Exception e) {
            log.error("上传并保存电器清单失败,projectId={},vehicleModelId={},userId={}", projectId, vehicleModelId, loginUser.getId(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }
    }

    @Override
    public List<ApplianceListVO> getApplianceList(Long projectId, Long vehicleModelId) {
        log.info("开始执行获取电器清单接口,projectId={},vehicleModelId={}", projectId, vehicleModelId);
        LambdaQueryWrapper<ApplianceList> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ApplianceList::getProjectId, projectId)
                .eq(ApplianceList::getVehicleModelId, vehicleModelId);
        List<ApplianceList> list = list(wrapper);
        return list.stream()
                .map(item -> {
                    ApplianceListVO vo = new ApplianceListVO();
                    vo.setId(item.getId());
                    vo.setModuleName(item.getApplianceListName());
                    return vo;
                })
                .toList();
    }

    @Override
    public Page<ApplianceListItemVO> getApplianceLists(Long projectId, Long vehicleModelId, ApplianceListRequest request) {
        log.info("开始执行获取电器清单详情接口,projectId={},vehicleModelId={},applianceListId={}", projectId, vehicleModelId, request.getApplianceListId());
        Page<ApplianceListItem> applianceListItemPage = getApplianceListItemsByApplianceId(projectId, vehicleModelId, request);
        List<ApplianceListItem> records = applianceListItemPage.getRecords();

        if (CollUtil.isEmpty(records)) {
            log.warn("获取电器清单详情列表,清单不存在,projectId={},vehicleModelId={},applianceListId={}", projectId, vehicleModelId, request.getApplianceListId());
            return null;
        }

        //根据清单id获取清单id对应清单名称
        Set<Long> applianceListIds = records.stream().map(ApplianceListItem::getApplianceListId).collect(Collectors.toSet());
        List<ApplianceList> applianceLists = applianceListMapper.selectByIds(applianceListIds);
        Map<Long, String> applianceListIdRefApplianceNameMap = applianceLists.stream()
                .collect(Collectors.toMap(ApplianceList::getId,
                        ApplianceList::getApplianceListName,
                        (x1, x2) -> x1)
                );
        //获取创建人信息
        Set<Long> creatorIds = records.stream().map(ApplianceListItem::getCreatorId).collect(Collectors.toSet());
        List<User> users = userMapper.selectByIds(creatorIds);
        Map<Long, String> userIdRefUsernameMap = users.stream()
                .collect(Collectors.toMap(User::getId,
                        User::getUsername,
                        (x1, x2) -> x1)
                );

        //组装结果
        List<ApplianceListItemVO> result = records.stream().map(circuitApplianceListItem -> {
            ApplianceListItemVO applianceListItemVO = new ApplianceListItemVO();
            BeanUtil.copyProperties(circuitApplianceListItem, applianceListItemVO);
            applianceListItemVO.setApplianceListName(applianceListIdRefApplianceNameMap.get(circuitApplianceListItem.getApplianceListId()));
            applianceListItemVO.setCreator(userIdRefUsernameMap.get(circuitApplianceListItem.getCreatorId()));
            CircuitNodeTypeEnum circuitNodeTypeEnum = CircuitNodeTypeEnum.getByType(circuitApplianceListItem.getType());
            if (ObjectUtil.isNotNull(circuitNodeTypeEnum)) {
                applianceListItemVO.setType(circuitNodeTypeEnum.getDesc());
            }
            return applianceListItemVO;
        }).toList();

        Page<ApplianceListItemVO> resultPage = new Page<>(request.getPageNum(), request.getPageSize());
        resultPage.setRecords(result);
        resultPage.setSize(applianceListItemPage.getSize());
        resultPage.setTotal(applianceListItemPage.getTotal());
        log.info("获取电器清单详情接口执行成功,projectId={},vehicleModelId={},applianceListId={},total={}", projectId, vehicleModelId, request.getApplianceListId(), resultPage.getTotal());
        return resultPage;
    }

    /**
     * 根据清单id获取清单详情信息
     */
    private Page<ApplianceListItem> getApplianceListItemsByApplianceId(Long projectId, Long vehicleModelId, ApplianceListRequest request) {
        Page<ApplianceListItem> page = new Page<>(request.getPageNum(), request.getPageSize());
        Long applianceListId = request.getApplianceListId();
        LambdaQueryWrapper<ApplianceListItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ApplianceListItem::getProjectId, projectId)
                .eq(ApplianceListItem::getVehicleModelId, vehicleModelId);

        if (ObjectUtil.isNull(applianceListId) || applianceListId <= 0) {
            //清单id为空查询全部
            return applianceListItemService.getApplianceListItemPage(page, wrapper);
        }

        ApplianceList applianceList = applianceListMapper.selectById(applianceListId);
        if (ObjectUtil.isNull(applianceList)) {
            return page;
        }

        wrapper.eq(ApplianceListItem::getApplianceListId, applianceListId);
        return applianceListItemService.getApplianceListItemPage(page, wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteApplianceList(Long id) {
        log.info("开始删除电器清单接口,id={}", id);

        ApplianceList applianceList = getById(id);
        if (ObjectUtil.isNull(applianceList)) {
            log.error("删除电器清单接口删除失败,清单不存在,id={}", id);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        try {
            boolean result = removeById(id);
            if (result) {
                applianceListItemService.deleteByApplianceListId(id);
            }
            return result;
        } catch (Exception e) {
            log.info("删除电器清单接口删除失败,id={}", id, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }
    }

    @Override
    public Boolean updateApplianceList(ApplianceListUpdateRequest request) {
        ApplianceList entity = new ApplianceList();
        entity.setId(request.getId());
        entity.setApplianceListName(request.getApplianceListName());
        return updateById(entity);
    }

    @Override
    public void exportApplianceList(Long projectId, Long vehicleModelId, HttpServletResponse response) {
        log.info("开始执行导出电器清单接口,projectId={},vehicleModelId={}", projectId, vehicleModelId);
        //查询电器清单模块
        List<ApplianceListVO> applianceList = getApplianceList(projectId, vehicleModelId);
        if (CollUtil.isEmpty(applianceList)) {
            log.error("导出电器清单接口执行失败,电器清单模块不存在,projectId={},vehicleModelId={}", projectId, vehicleModelId);
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }

        //查询电器清单模块对应的电器清单详情
        Set<Long> applianceIdList = applianceList.stream().map(ApplianceListVO::getId).collect(Collectors.toSet());
        List<ApplianceListItem> applianceListItems = applianceListItemService.getItemByApplianceIds(applianceIdList);

        //清单详情根据清单id分组
        Map<Long, List<ApplianceListItem>> applianceListIdRefItemsMap = applianceListItems.stream().collect(Collectors.groupingBy(ApplianceListItem::getApplianceListId));

        //导出：每个清单名称对应一个 sheet（保持清单出现顺序，空清单也出 sheet）
        Map<String, List<ApplianceListTableHeader>> sheetDataMap = new LinkedHashMap<>();
        Set<String> usedSheetNames = new LinkedHashSet<>();
        for (ApplianceListVO module : applianceList) {
            //sheet 名先清洗去重，避免同名清单在 Map 中相互覆盖（去重规则与 ExcelUtil 内部一致）
            String sheetName = ExcelUtil.sanitizeSheetName(module.getModuleName(), usedSheetNames);

            //空清单也要写出（仅表头行），保证每个清单名称都有对应 sheet
            List<ApplianceListItem> moduleItems = applianceListIdRefItemsMap.getOrDefault(module.getId(), List.of());
            //同一 sheet 内按明细 id 升序，保证多次导出结果稳定
            List<ApplianceListTableHeader> rows = moduleItems.stream()
                    .sorted(Comparator.comparing(ApplianceListItem::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                    .map(item -> {
                        ApplianceListTableHeader header = new ApplianceListTableHeader();
                        BeanUtil.copyProperties(item, header);
                        return header;
                    })
                    .toList();

            sheetDataMap.put(sheetName, rows);
        }

        //统一走通用 Excel 多 sheet 导出（内部负责响应头、sheet 名清洗去重与异常包装）
        ExcelUtil.exportToResponse(response, "电器清单.xlsx", ApplianceListTableHeader.class, sheetDataMap);
        log.info("导出电器清单接口执行成功,projectId={},vehicleModelId={},sheetSize={}", projectId, vehicleModelId, sheetDataMap.size());
    }

    @Override
    public void downloadApplianceTemplate(HttpServletResponse response) {
        log.info("开始执行导出电器清单模板接口");
        try (InputStream inputStream = minioManager.getFile("/template/appliance/电器清单模板.xlsx")) {
            //响应头：附件下载（复用通用响应头方法）
            ExcelUtil.setAttachmentHeader(response, "电器清单模板.xlsx");

            IoUtil.copy(inputStream, response.getOutputStream());
            log.info("导出电器清单模板接口执行成功");
        } catch (Exception e) {
            log.error("导出电器清单模板接口执行失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }
    }
}

