package com.forcartech.service.circuit.impl;

import cn.hutool.core.text.CharSequenceUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.forcartech.common.core.color.WireColorParseResult;
import com.forcartech.common.core.color.WireColorResolver;
import com.forcartech.common.core.color.WireColorStatus;
import com.forcartech.mapper.circuit.CircuitWiresMapper;
import com.forcartech.mapper.circuit.DictWireColorAliasMapper;
import com.forcartech.mapper.circuit.DictWireColorMapper;
import com.forcartech.model.entity.CircuitWires;
import com.forcartech.model.entity.DictWireColor;
import com.forcartech.model.entity.DictWireColorAlias;
import com.forcartech.service.circuit.CircuitWiresService;
import com.forcartech.service.circuit.DictWireColorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 线色字典维护服务实现。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 见 {@link DictWireColorService}。查询统一返回「车型行 + 通用模板」合并后的视图，
 * 写入一律落到具体车型行；改所属车型不被允许（要迁移请重新新增）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DictWireColorServiceImpl extends ServiceImpl<DictWireColorMapper, DictWireColor>
        implements DictWireColorService {

    private final DictWireColorMapper dictColorMapper;
    private final DictWireColorAliasMapper dictAliasMapper;
    private final WireColorResolver wireColorResolver;
    private final CircuitWiresService circuitWiresService;
    private final CircuitWiresMapper circuitWiresMapper;

    @Override
    public List<DictWireColor> listBase(Boolean enabledOnly, Long vehicleModelId) {
        long modelId = modelIdOf(vehicleModelId);
        LambdaQueryWrapper<DictWireColor> wrapper = new LambdaQueryWrapper<>();
        if (modelId == WireColorResolver.TEMPLATE_MODEL_ID) {
            wrapper.eq(DictWireColor::getVehicleModelId, WireColorResolver.TEMPLATE_MODEL_ID);
        } else {
            wrapper.in(DictWireColor::getVehicleModelId,
                    WireColorResolver.TEMPLATE_MODEL_ID, modelId);
        }
        List<DictWireColor> rows = list(wrapper);

        // 同色码车型行覆盖通用模板：先铺模板，再用车型行覆盖（保留模板的插入序）
        Map<String, DictWireColor> merged = new LinkedHashMap<>();
        for (DictWireColor row : rows) {
            if (modelIdOf(row.getVehicleModelId()) == WireColorResolver.TEMPLATE_MODEL_ID) {
                merged.put(colorKey(row.getColorCode()), row);
            }
        }
        for (DictWireColor row : rows) {
            if (modelIdOf(row.getVehicleModelId()) != WireColorResolver.TEMPLATE_MODEL_ID) {
                String key = colorKey(row.getColorCode());
                fillFromTemplate(row, merged.get(key));
                merged.put(key, row);
            }
        }

        List<DictWireColor> result = new ArrayList<>(merged.values());
        if (Boolean.TRUE.equals(enabledOnly)) {
            result.removeIf(r -> r.getEnabled() != null && r.getEnabled() == 0);
        }
        result.sort(Comparator
                .comparing(DictWireColor::getSortNo, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(r -> colorKey(r.getColorCode())));
        return result;
    }

    @Override
    public boolean addBase(DictWireColor dto) {
        if (dto == null || CharSequenceUtil.isBlank(dto.getColorCode())) {
            return false;
        }
        dto.setVehicleModelId(modelIdOf(dto.getVehicleModelId()));
        dto.setColorCode(colorKey(dto.getColorCode()));
        // 唯一键不含 is_delete：逻辑删除的残留行仍占键，不清掉就永远加不回来
        DictWireColor exist = dictColorMapper.selectRawByCode(dto.getVehicleModelId(), dto.getColorCode());
        if (exist != null) {
            if (exist.getIsDelete() == null || exist.getIsDelete() == 0) {
                log.warn("新增基色失败,同车型下色码已存在,vehicleModelId={},colorCode={}",
                        dto.getVehicleModelId(), dto.getColorCode());
                return false;
            }
            log.info("清理逻辑删除残留行,dict_wire_color,id={},vehicleModelId={},colorCode={}",
                    exist.getId(), dto.getVehicleModelId(), dto.getColorCode());
            dictColorMapper.deletePhysically(exist.getId());
        }
        boolean ok;
        try {
            ok = save(dto);
        } catch (DuplicateKeyException e) {
            // 并发下两个请求同时清残留再插入，后到的仍会撞键
            log.error("新增基色失败,唯一键冲突,vehicleModelId={},colorCode={}",
                    dto.getVehicleModelId(), dto.getColorCode(), e);
            return false;
        }
        if (ok) {
            wireColorResolver.refresh();
        }
        return ok;
    }

    @Override
    public boolean updateBase(DictWireColor dto) {
        if (dto == null || dto.getId() == null) {
            return false;
        }
        DictWireColor exist = getById(dto.getId());
        if (exist == null) {
            return false;
        }
        // 所属车型不参与修改：调用方塞了车型也只记日志，不能顺着它迁移（会改到别的车型的配置）
        if (dto.getVehicleModelId() != null
                && modelIdOf(dto.getVehicleModelId()) != modelIdOf(exist.getVehicleModelId())) {
            log.warn("修改基色忽略所属车型,id={},from={},to={}", dto.getId(),
                    exist.getVehicleModelId(), dto.getVehicleModelId());
        }
        if (CharSequenceUtil.isNotBlank(dto.getColorCode())) {
            dto.setColorCode(colorKey(dto.getColorCode()));
        }
        // 车型字段一律不写回，避免 NOT_NULL 策略外的误改
        dto.setVehicleModelId(null);
        boolean ok = updateById(dto);
        if (ok) {
            wireColorResolver.refresh();
        }
        return ok;
    }

    @Override
    public boolean disableBase(Long id) {
        DictWireColor exist = getById(id);
        if (exist == null) {
            return false;
        }
        exist.setEnabled(0);
        boolean ok = updateById(exist);
        if (ok) {
            wireColorResolver.refresh();
        }
        return ok;
    }

    @Override
    public List<DictWireColorAlias> listAlias(String colorCode, Long vehicleModelId) {
        long modelId = modelIdOf(vehicleModelId);
        LambdaQueryWrapper<DictWireColorAlias> wrapper = new LambdaQueryWrapper<>();
        if (modelId == WireColorResolver.TEMPLATE_MODEL_ID) {
            wrapper.eq(DictWireColorAlias::getVehicleModelId, WireColorResolver.TEMPLATE_MODEL_ID);
        } else {
            wrapper.in(DictWireColorAlias::getVehicleModelId,
                    WireColorResolver.TEMPLATE_MODEL_ID, modelId);
        }
        // colorCode 过滤不能下推到 SQL：车型行可能把通用模板的别名改指到别的色码，
        // 先合并出生效视图、再按最终指向过滤才准
        List<DictWireColorAlias> rows = dictAliasMapper.selectList(wrapper);

        // 同名别名车型行覆盖通用模板
        Map<String, DictWireColorAlias> merged = new LinkedHashMap<>();
        for (DictWireColorAlias row : rows) {
            if (modelIdOf(row.getVehicleModelId()) == WireColorResolver.TEMPLATE_MODEL_ID) {
                merged.put(aliasKey(row.getAlias()), row);
            }
        }
        for (DictWireColorAlias row : rows) {
            if (modelIdOf(row.getVehicleModelId()) != WireColorResolver.TEMPLATE_MODEL_ID) {
                merged.put(aliasKey(row.getAlias()), row);
            }
        }
        List<DictWireColorAlias> result = new ArrayList<>(merged.values());
        if (CharSequenceUtil.isNotBlank(colorCode)) {
            String code = colorKey(colorCode);
            result.removeIf(r -> !code.equals(colorKey(r.getColorCode())));
        }
        return result;
    }

    @Override
    public boolean addAlias(DictWireColorAlias dto) {
        if (dto == null || CharSequenceUtil.isBlank(dto.getAlias())
                || CharSequenceUtil.isBlank(dto.getColorCode())) {
            return false;
        }
        dto.setVehicleModelId(modelIdOf(dto.getVehicleModelId()));
        // 归一化必须与解析器查表口径完全一致（含全角转半角），否则补了别名依然解析不出
        dto.setAlias(WireColorResolver.normalize(dto.getAlias()));
        dto.setColorCode(WireColorResolver.normalize(dto.getColorCode()));
        if (CharSequenceUtil.isBlank(dto.getSource())) {
            dto.setSource("manual");
        }
        // 别名删除是逻辑删除，删掉的行仍占唯一键，否则「删了再加回来」会一直失败
        DictWireColorAlias exist = dictAliasMapper.selectRawByAlias(dto.getVehicleModelId(), dto.getAlias());
        if (exist != null) {
            if (exist.getIsDelete() == null || exist.getIsDelete() == 0) {
                log.warn("新增别名失败,同车型下别名已存在,vehicleModelId={},alias={}",
                        dto.getVehicleModelId(), dto.getAlias());
                return false;
            }
            log.info("清理逻辑删除残留行,dict_wire_color_alias,id={},vehicleModelId={},alias={}",
                    exist.getId(), dto.getVehicleModelId(), dto.getAlias());
            dictAliasMapper.deletePhysically(exist.getId());
        }
        int rows;
        try {
            rows = dictAliasMapper.insert(dto);
        } catch (DuplicateKeyException e) {
            log.error("新增别名失败,唯一键冲突,vehicleModelId={},alias={}",
                    dto.getVehicleModelId(), dto.getAlias(), e);
            return false;
        }
        boolean ok = rows > 0;
        if (ok) {
            wireColorResolver.refresh();
        }
        return ok;
    }

    @Override
    public boolean deleteAlias(Long id) {
        if (id == null) {
            return false;
        }
        // @TableLogic 使 deleteById 走逻辑删除
        int rows = dictAliasMapper.deleteById(id);
        boolean ok = rows > 0;
        if (ok) {
            wireColorResolver.refresh();
        }
        return ok;
    }

    @Override
    public void refreshResolver() {
        wireColorResolver.refresh();
    }

    @Override
    public Map<String, Long> unmappedStats(Long vehicleModelId) {
        List<Map<String, Object>> rows = circuitWiresMapper.selectUnmappedColorStats(vehicleModelId);
        Map<String, Long> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Object colorObj = row.get("wireColor");
            Object cntObj = row.get("cnt");
            String color = colorObj == null ? "" : colorObj.toString();
            long cnt = cntObj instanceof Number ? ((Number) cntObj).longValue() : 0L;
            result.put(color, cnt);
        }
        return result;
    }

    @Override
    public long reparse(Long vehicleModelId, Boolean full) {
        // 按车型分组解析：不同车型的字典不同，不能一次性用同一份字典扫全表
        List<Long> modelIds = vehicleModelId != null
                ? List.of(vehicleModelId)
                : circuitWiresMapper.selectWireVehicleModelIds();
        long total = 0;
        for (Long modelId : modelIds) {
            total += reparseOne(modelIdOf(modelId), Boolean.TRUE.equals(full));
        }
        log.info("线色重解析完成，车型数 {}，处理 {} 条记录", modelIds.size(), total);
        return total;
    }

    /**
     * 重解析单个车型的记录。
     *
     * @param modelId 车型ID（0 表示未绑定车型的历史行）
     * @param full    true 重算全部行，false 只重扫未识别/空编码
     * @return 处理条数
     */
    private long reparseOne(long modelId, boolean full) {
        LambdaQueryWrapper<CircuitWires> wrapper = new LambdaQueryWrapper<>();
        if (modelId == WireColorResolver.TEMPLATE_MODEL_ID) {
            wrapper.and(w -> w.eq(CircuitWires::getVehicleModelId, WireColorResolver.TEMPLATE_MODEL_ID)
                    .or().isNull(CircuitWires::getVehicleModelId));
        } else {
            wrapper.eq(CircuitWires::getVehicleModelId, modelId);
        }
        if (!full) {
            wrapper.and(w -> w.eq(CircuitWires::getWireColorStatus, WireColorStatus.UNMAPPED.getCode())
                    .or(x -> x.isNull(CircuitWires::getWireColorCode)
                            .or().eq(CircuitWires::getWireColorCode, "")));
        }
        List<CircuitWires> list = circuitWiresService.list(wrapper);
        if (list.isEmpty()) {
            return 0;
        }
        for (CircuitWires wires : list) {
            WireColorParseResult res = wireColorResolver.resolve(wires.getWireColor(), modelId);
            wires.setWireColorCode(res.getCode());
            wires.setWireColorStatus(res.getStatus() == null ? null : res.getStatus().getCode());
        }
        circuitWiresService.updateBatchById(list);
        return list.size();
    }

    /**
     * 覆盖行只存差异：未填的字段沿用通用模板，避免「只改色值把中文名清空」。
     */
    private static void fillFromTemplate(DictWireColor row, DictWireColor template) {
        if (template == null) {
            return;
        }
        if (CharSequenceUtil.isBlank(row.getNameZh())) {
            row.setNameZh(template.getNameZh());
        }
        if (CharSequenceUtil.isBlank(row.getCssHex())) {
            row.setCssHex(template.getCssHex());
        }
        if (row.getSortNo() == null) {
            row.setSortNo(template.getSortNo());
        }
        if (row.getEnabled() == null) {
            row.setEnabled(template.getEnabled());
        }
    }

    private static long modelIdOf(Long vehicleModelId) {
        return vehicleModelId == null ? WireColorResolver.TEMPLATE_MODEL_ID : vehicleModelId;
    }

    private static String colorKey(String colorCode) {
        return colorCode == null ? "" : colorCode.trim().toLowerCase(Locale.ROOT);
    }

    private static String aliasKey(String alias) {
        return alias == null ? "" : alias.trim().toLowerCase(Locale.ROOT);
    }
}
