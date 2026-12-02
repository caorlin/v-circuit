package com.forcartech.service.circuit;

import com.forcartech.model.entity.DictWireColor;
import com.forcartech.model.entity.DictWireColorAlias;

import java.util.List;
import java.util.Map;

/**
 * 线色字典维护服务。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 基色 / 别名 的增改查，以及出图解析器刷新、未识别统计、重解析。
 * 字典按车型隔离：vehicleModelId = 0 为通用模板，车型行覆盖同名色码与别名；
 * 查询类接口返回「车型行 + 通用模板」合并后的生效视图，每项只出现一次。
 */
public interface DictWireColorService {

    /**
     * 基色列表（车型生效视图：同色码车型行覆盖通用模板）
     *
     * @param enabledOnly    是否只返回启用的
     * @param vehicleModelId 车型ID，为空或 0 表示只看通用模板
     */
    List<DictWireColor> listBase(Boolean enabledOnly, Long vehicleModelId);

    /**
     * 新增基色（车型行即「覆盖通用模板」）
     */
    boolean addBase(DictWireColor dto);

    /**
     * 修改基色（含停用：enabled=0）；不允许改所属车型
     */
    boolean updateBase(DictWireColor dto);

    /**
     * 停用基色
     */
    boolean disableBase(Long id);

    /**
     * 别名列表（车型生效视图：同名别名车型行覆盖通用模板）
     *
     * @param colorCode      基色色码，可为 null 表示全部
     * @param vehicleModelId 车型ID，为空或 0 表示只看通用模板
     */
    List<DictWireColorAlias> listAlias(String colorCode, Long vehicleModelId);

    /**
     * 新增别名
     */
    boolean addAlias(DictWireColorAlias dto);

    /**
     * 删除别名（逻辑删除；车型行删除等于取消覆盖，回落通用模板）
     */
    boolean deleteAlias(Long id);

    /**
     * 手动刷新解析器内存缓存
     */
    void refreshResolver();

    /**
     * 统计未识别线色的去重原值及出现次数。
     *
     * @param vehicleModelId 车型ID；为空表示不限车型（兼容旧前端）
     * @return 原值 -> 次数
     */
    Map<String, Long> unmappedStats(Long vehicleModelId);

    /**
     * 触发重解析：按车型分组扫描 circuit_wires 重新解析并更新，幂等。
     *
     * @param vehicleModelId 车型ID；为空表示全部车型
     * @param full           true 时重算该车型全部行，false 只重扫未识别/编码为空的记录。
     *                       改别名指向后已映射行不会进默认扫描范围，需用 full
     * @return 实际重解析的记录数
     */
    long reparse(Long vehicleModelId, Boolean full);
}
