package com.forcartech.service.circuit;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.forcartech.model.dto.circuit.ApplianceListUpdateRequest;
import com.forcartech.model.dto.circuit.ApplianceListRequest;
import com.forcartech.model.entity.ApplianceList;
import com.baomidou.mybatisplus.extension.service.IService;
import com.forcartech.model.vo.circuit.ApplianceListVO;
import com.forcartech.model.vo.circuit.ApplianceListItemVO;
import com.forcartech.model.vo.user.LoginUserVO;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * @author damin
 * @description 针对表【circuit_appliance_list(电器模块定义表)】的数据库操作Service
 * @createDate 2026-07-16 11:33:53
 */
public interface ApplianceListService extends IService<ApplianceList> {

    /**
     * 上传电器清单接口
     *
     * @param file           文件
     * @param projectId      项目id
     * @param vehicleModelId 车型id
     * @param loginUser      当前登录用户
     * @return 是否成功
     */
    Boolean uploadApplianceList(MultipartFile file, Long projectId, Long vehicleModelId, LoginUserVO loginUser);

    /**
     * 根据项目ID和车型ID查询电器清单模块列表（id -> moduleName）
     *
     * @param projectId      项目ID
     * @param vehicleModelId 车型ID
     * @return 电器清单模块列表
     */
    List<ApplianceListVO> getApplianceList(Long projectId, Long vehicleModelId);

    /**
     * 获取电器清单详情
     *
     * @param projectId      项目id
     * @param vehicleModelId 车型id
     * @param request
     * @return
     */
    Page<ApplianceListItemVO> getApplianceLists(Long projectId, Long vehicleModelId, ApplianceListRequest request);

    /**
     * 删除电器清单
     *
     * @param id 电器清单id
     * @return
     */
    Boolean deleteApplianceList(Long id);

    /**
     * 
     *
     * @param request 
     * @return 
     */
    Boolean updateApplianceList(ApplianceListUpdateRequest request);

    /**
     * 导出电器清单（每个清单名称对应一个 sheet，导出为 xlsx 附件）
     *
     * @param projectId      项目id
     * @param vehicleModelId 车型id
     * @param response       HTTP 响应，附件以流式方式直接写入
     */
    void exportApplianceList(Long projectId, Long vehicleModelId, HttpServletResponse response);

    /**
     * 下载电器清单模板
     *
     * @param response HTTP 响应，附件以流式方式直接写入
     */
    void downloadApplianceTemplate(HttpServletResponse response);
}
