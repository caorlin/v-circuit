package com.forcartech.service.project.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forcartech.common.core.symbol.SymbolGeometryValidator;
import com.forcartech.common.exception.BusinessException;
import com.forcartech.common.exception.ErrorCode;
import com.forcartech.common.util.ThrowUtils;
import com.forcartech.mapper.project.FuseColorMapper;
import com.forcartech.mapper.project.ShapeStyleMapper;
import com.forcartech.mapper.project.SymbolGeometryMapper;
import com.forcartech.mapper.system.UserProjectMapper;
import com.forcartech.model.dto.project.StandardFuseColorSaveRequest;
import com.forcartech.model.dto.project.StandardShapeStyleSaveRequest;
import com.forcartech.model.dto.project.StandardSymbolGenerateRequest;
import com.forcartech.model.dto.project.StandardSymbolGeometrySaveRequest;
import com.forcartech.model.dto.project.SymbolStyle;
import com.forcartech.model.entity.FuseColor;
import com.forcartech.model.entity.ShapeStyle;
import com.forcartech.model.entity.SymbolGeometry;
import com.forcartech.model.entity.UserProject;
import com.forcartech.model.enums.StyleTypeEnum;
import com.forcartech.model.vo.project.StandardVO;
import com.forcartech.model.vo.user.LoginUserVO;
import com.forcartech.service.circuit.AiGenerateService;
import com.forcartech.service.project.StandardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * @author zyj
 * @date 2026/9/21 09:38
 * @description
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StandardServiceImpl implements StandardService {

    /** AI 重绘产物的来源标记，落 {@code circuit_standard_symbol_geometry.source} */
    private static final String SOURCE_AI = "ai";

    /** 几何来源列宽（{@code source varchar(20)}） */
    private static final int MAX_SOURCE_CHARS = 20;

    private final FuseColorMapper fuseColorMapper;
    private final ShapeStyleMapper shapeStyleMapper;
    private final SymbolGeometryMapper symbolGeometryMapper;
    private final UserProjectMapper userProjectMapper;
    private final AiGenerateService aiGenerateService;

    @Override
    public StandardVO getStandardDetail(Long projectId) {
        log.info("开始执行获取标准详情接口, projectId={}", projectId);
        List<FuseColor> fuseColorList = getFuseColorList(projectId);
        List<ShapeStyle> shapeStyleList = getShapeStyleList(projectId);
        List<SymbolGeometry> symbolGeometryList = getSymbolGeometryList(projectId);
        StandardVO standardVO = new StandardVO();
        standardVO.setProjectId(projectId);
        standardVO.setSymbols(symbolGeometryList);
        standardVO.setFuseColors(fuseColorList);
        standardVO.setShapeStyles(shapeStyleList);
        return standardVO;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String generateStandard(Long projectId, StandardSymbolGenerateRequest request, MultipartFile file) {
        log.info("开始执行生成标准符号接口, projectId={}, symbolKey={}", projectId, request.getSymbolKey());
        //获取对应符号的几何行（复用活行 / 清掉逻辑删的残留行，见 prepareSymbolGeometryRow）
        SymbolGeometry symbolGeometry = prepareSymbolGeometryRow(projectId, request.getSymbolKey());
        //获取节点详细信息
        ShapeStyle shapeStyle = getShapeStyle(projectId, request.getSymbolKey());
        if (ObjectUtil.isNull(shapeStyle)) {
            shapeStyle = new ShapeStyle();
        }
        //根据symbolGeometry生成标准符号
        String result = aiGenerateService.drawSymbolGeometry(file, JSONUtil.toJsonStr(request));
        if (StrUtil.isBlank(result)) {
            log.error("生成标准符号失败，circuitNode为空");
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "生成标准符号失败");
        }
        try {
            SymbolStyle symbolStyle = JSONUtil.toBean(result, SymbolStyle.class);
            shapeStyle.setShapeKey(request.getSymbolKey());
            shapeStyle.setProjectId(projectId);
            shapeStyle.setTokens(JSONUtil.toJsonStr(symbolStyle.getElements()));
            shapeStyleMapper.insertOrUpdate(shapeStyle);

            symbolGeometry.setProjectId(projectId);
            symbolGeometry.setSymbolKey(request.getSymbolKey());
            symbolGeometry.setGeometry(result);
            symbolGeometry.setSource(SOURCE_AI);
            symbolGeometryMapper.insertOrUpdate(symbolGeometry);
            log.info("生成标准符号成功, projectId={}, symbolKey={}", projectId, request.getSymbolKey());
            return result;
        } catch (Exception e) {
            log.error("生成标准符号失败, projectId={}, symbolKey={}", projectId, request.getSymbolKey(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "生成标准符号失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean resetAllStandard(Long projectId) {
        log.info("开始执行重置项目所有标准接口, projectId={}", projectId);
        try {
            deleteSymbolGeometryByProjectId(projectId);
            deleteFuseColorByProjectId(projectId);
            deleteShapeStyleByProjectId(projectId);
            log.info("重置项目所有标准成功, projectId={}", projectId);
            return true;
        } catch (Exception e) {
            log.error("重置项目所有标准失败, projectId={}", projectId, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "重置项目所有标准失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean resetStandard(Long projectId, String symbolKey) {
        log.info("开始执行重置项目标准接口, projectId={}, symbolKey={}", projectId, symbolKey);
        StyleTypeEnum enumBySymbol = StyleTypeEnum.getEnumBySymbol(symbolKey);
        if (ObjectUtil.isNull(enumBySymbol)) {
            log.error("重置项目标准失败, 未知的symbolKey={}", symbolKey);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "未知的symbolKey");
        }
        if (enumBySymbol == StyleTypeEnum.FUSE) {
            deleteFuseColorByProjectIdAndSymbolKey(projectId, symbolKey);
        }
        deleteShapeStyleByProjectIdAndSymbolKey(projectId, symbolKey);
        deleteSymbolGeometryByProjectIdAndSymbolKey(projectId, symbolKey);
        log.info("重置项目标准成功, projectId={}, symbolKey={}", projectId, symbolKey);
        return true;
    }

    @Override
    public Boolean saveShapeStyle(Long projectId, StandardShapeStyleSaveRequest request) {
        String shapeKey = request.getShapeKey();
        StandardShapeStyleSaveRequest.ShapeTokens tokens = request.getTokens();
        log.info("开始执行保存形状样式接口, projectId={}, shapeKey={}", projectId, shapeKey);
        StyleTypeEnum enumBySymbol = StyleTypeEnum.getEnumBySymbol(shapeKey);
        if (ObjectUtil.isNull(enumBySymbol)) {
            log.error("保存形状样式失败, 未知的shapeKey={}", shapeKey);
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "未知的shapeKey");
        }

        //处理连线样式
        if (enumBySymbol.getSymbol().equals(StyleTypeEnum.CIRCUIT_WIRE.getSymbol()) && ObjectUtil.isNotNull(tokens)){
            if (ObjectUtil.isNull(tokens.getOuterWidth()) || ObjectUtil.isNull(tokens.getInnerWidth())){
                log.error("保存形状样式失败, 连线样式缺少外径或内径设置, shapeKey={}", shapeKey);
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "连线样式缺少外径或内径设置");
            }
            if (tokens.getInnerWidth() >= tokens.getOuterWidth()) {
                log.error("保存形状样式失败, 连线样式内径不能大于或等于外径, shapeKey={}", shapeKey);
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "连线样式内径不能大于或等于外径");
            }
        }

        try {
            ShapeStyle shapeStyle = getShapeStyle(projectId, shapeKey);
            if (ObjectUtil.isNull(shapeStyle)) {
                shapeStyle = new ShapeStyle();
            }
            shapeStyle.setShapeKey(shapeKey);
            shapeStyle.setTokens(JSONUtil.toJsonStr(tokens));
            shapeStyle.setProjectId(projectId);
            shapeStyleMapper.insertOrUpdate(shapeStyle);
            log.info("保存形状样式成功, projectId={}, shapeKey={}", projectId, shapeKey);
            return true;
        } catch (Exception e) {
            log.error("保存形状样式失败, projectId={}, shapeKey={}", projectId, shapeKey, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "保存形状样式失败");
        }
    }

    @Override
    public Boolean saveFuseColor(Long projectId, StandardFuseColorSaveRequest request) {
        log.info("开始执行保存熔丝颜色接口, projectId={}, fuseKey={}", projectId, request.getFuseKey());
        try {
            FuseColor fuseColor = getFuseColor(projectId, request.getFuseKey());
            if (ObjectUtil.isNull(fuseColor)) {
                fuseColor = new FuseColor();
            }
            fuseColor.setProjectId(projectId);
            fuseColor.setFuseKey(request.getFuseKey());
            fuseColor.setColor(request.getColor());
            fuseColorMapper.insertOrUpdate(fuseColor);
            log.info("保存熔丝颜色成功, projectId={}, fuseKey={}", projectId, request.getFuseKey());
            return true;
        } catch (Exception e) {
            log.error("保存熔丝颜色失败, projectId={}, fuseKey={}", projectId, request.getFuseKey(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "保存熔丝颜色失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean saveSymbolGeometry(Long projectId, StandardSymbolGeometrySaveRequest request,
                                      LoginUserVO loginUser) {
        ThrowUtils.throwIf(request == null, ErrorCode.PARAMS_ERROR, "请求参数不能为空");
        log.info("开始执行保存符号几何接口, projectId={}, symbolKey={}, source={}",
                projectId, request.getSymbolKey(), request.getSource());
        ensureProjectBound(projectId, loginUser);
        String symbolKeyReason = SymbolGeometryValidator.validateSymbolKey(request.getSymbolKey());
        ThrowUtils.throwIf(symbolKeyReason != null, ErrorCode.PARAMS_ERROR, symbolKeyReason);
        // 几何白名单闸门：reason 带下标与键名，前端可直接展示让用户自修
        SymbolGeometryValidator.Result checked = SymbolGeometryValidator.check(request.getGeometry());
        ThrowUtils.throwIf(!checked.ok(), ErrorCode.PARAMS_ERROR, checked.reason());

        try {
            SymbolGeometry symbolGeometry = prepareSymbolGeometryRow(projectId, request.getSymbolKey());
            symbolGeometry.setGeometry(checked.json());
            symbolGeometry.setSource(normalizeSource(request.getSource()));
            symbolGeometryMapper.insertOrUpdate(symbolGeometry);
            log.info("保存符号几何成功, projectId={}, symbolKey={}", projectId, request.getSymbolKey());
            return true;
        } catch (Exception e) {
            log.error("保存符号几何失败, projectId={}, symbolKey={}", projectId, request.getSymbolKey(), e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "保存符号几何失败");
        }
    }

    @Override
    public Boolean resetFuseStyle(Long projectId, String fuseKey) {
        log.info("开始执行重置熔丝样式接口, projectId={}, fuseKey={}", projectId, fuseKey);
        try {
            deleteFuseColorByProjectIdAndSymbolKey(projectId, fuseKey);
            log.info("重置熔丝样式成功, projectId={}, fuseKey={}", projectId, fuseKey);
            return true;
        } catch (Exception e) {
            log.error("重置熔丝样式失败, projectId={}, fuseKey={}", projectId, fuseKey, e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "重置熔丝样式失败");
        }
    }

    /**
     * 项目归属校验：当前用户须绑定 {@code projectId}（查 {@code sys_user_project}）。
     *
     * <p>与电路图模块同一处判定（{@code CircuitServiceImpl.ensureProjectBound}），
     * 只是提示文案沿用接口文档的口径。读 / 写几何都靠它拦住「换个 projectId 就改别人标准」。
     *
     * @param projectId 项目ID
     * @param loginUser 登录用户
     * @throws BusinessException 未登录用户或未绑定 → {@code 40300}
     */
    private void ensureProjectBound(Long projectId, LoginUserVO loginUser) {
        if (loginUser == null || ObjectUtil.isEmpty(loginUser.getId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ERROR, "无权在该项目下创建电路图");
        }
        LambdaQueryWrapper<UserProject> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(UserProject::getUserId, loginUser.getId())
                .eq(UserProject::getProjectId, projectId);
        List<UserProject> bindings = userProjectMapper.selectList(wrapper);
        if (CollUtil.isEmpty(bindings)) {
            log.warn("用户未绑定项目,userId={},projectId={}", loginUser.getId(), projectId);
            throw new BusinessException(ErrorCode.FORBIDDEN_ERROR, "无权在该项目下创建电路图");
        }
    }

    /**
     * 取几何行用于覆盖写入。
     *
     * <p>命中活行则复用（保留 {@code id} / {@code create_time}，{@code updateById} 正常生效）；
     * 查不到时先<b>物理清除</b>同键残留行再新建 —— 唯一键 {@code uk_project_symbol} 是物理唯一键，
     * 被 {@code resetStandard} 逻辑删过的行仍在表里，而 {@code selectOne} / {@code updateById}
     * 都会自动带 {@code is_delete = 0}，既看不见也改不到它，直接 insert 会撞唯一键报
     * 「Duplicate entry」。本方法同时修掉 AI 路径（{@code generateStandard}）的同一个坑。
     */
    private SymbolGeometry prepareSymbolGeometryRow(Long projectId, String symbolKey) {
        SymbolGeometry symbolGeometry = getSymbolGeometry(projectId, symbolKey);
        if (ObjectUtil.isNull(symbolGeometry)) {
            symbolGeometryMapper.deletePhysically(projectId, symbolKey);
            symbolGeometry = new SymbolGeometry();
            // 显式写 0：不依赖建表默认值，也不依赖 MP 对 null 字段的「省略该列」策略
            symbolGeometry.setIsDelete(0);
        }
        symbolGeometry.setProjectId(projectId);
        symbolGeometry.setSymbolKey(symbolKey);
        return symbolGeometry;
    }

    /**
     * {@code source} 仅审计用，不做白名单（前端可能新增来源）；空串按「不写」处理，
     * 超长按列宽截断并打 warn —— 审计字段不值得让整次保存失败。
     */
    private String normalizeSource(String source) {
        if (StrUtil.isBlank(source)) {
            return null;
        }
        String trimmed = source.trim();
        if (trimmed.length() > MAX_SOURCE_CHARS) {
            log.warn("几何来源超长被截断,原长度={},上限={}", trimmed.length(), MAX_SOURCE_CHARS);
            return trimmed.substring(0, MAX_SOURCE_CHARS);
        }
        return trimmed;
    }

    private FuseColor getFuseColor(Long projectId, String fuseKey) {
        LambdaQueryWrapper<FuseColor> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FuseColor::getProjectId, projectId);
        wrapper.eq(FuseColor::getFuseKey, fuseKey);
        return fuseColorMapper.selectOne(wrapper);
    }

    private void deleteSymbolGeometryByProjectIdAndSymbolKey(Long projectId, String symbolKey) {
        LambdaQueryWrapper<SymbolGeometry> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SymbolGeometry::getProjectId, projectId);
        wrapper.eq(SymbolGeometry::getSymbolKey, symbolKey);
        symbolGeometryMapper.delete(wrapper);
    }

    private void deleteFuseColorByProjectIdAndSymbolKey(Long projectId, String symbolKey) {
        LambdaQueryWrapper<FuseColor> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FuseColor::getProjectId, projectId);
        wrapper.eq(FuseColor::getFuseKey, symbolKey);
        fuseColorMapper.delete(wrapper);
    }

    private void deleteShapeStyleByProjectIdAndSymbolKey(Long projectId, String symbolKey) {
        LambdaQueryWrapper<ShapeStyle> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ShapeStyle::getProjectId, projectId);
        wrapper.eq(ShapeStyle::getShapeKey, symbolKey);
        shapeStyleMapper.delete(wrapper);
    }


    private ShapeStyle getShapeStyle(Long projectId, String symbolKey) {
        LambdaQueryWrapper<ShapeStyle> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ShapeStyle::getProjectId, projectId);
        wrapper.eq(ShapeStyle::getShapeKey, symbolKey);
        return shapeStyleMapper.selectOne(wrapper);
    }

    private void deleteSymbolGeometryByProjectId(Long projectId) {
        LambdaQueryWrapper<SymbolGeometry> wrapper = new LambdaQueryWrapper<SymbolGeometry>()
                .eq(SymbolGeometry::getProjectId, projectId);
        symbolGeometryMapper.delete(wrapper);
    }

    private void deleteFuseColorByProjectId(Long projectId) {
        LambdaQueryWrapper<FuseColor> wrapper = new LambdaQueryWrapper<FuseColor>()
                .eq(FuseColor::getProjectId, projectId);
        fuseColorMapper.delete(wrapper);
    }

    private void deleteShapeStyleByProjectId(Long projectId) {
        LambdaQueryWrapper<ShapeStyle> wrapper = new LambdaQueryWrapper<ShapeStyle>()
                .eq(ShapeStyle::getProjectId, projectId);
        shapeStyleMapper.delete(wrapper);
    }

    private SymbolGeometry getSymbolGeometry(Long projectId, String symbolKey) {
        LambdaQueryWrapper<SymbolGeometry> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SymbolGeometry::getProjectId, projectId);
        wrapper.eq(SymbolGeometry::getSymbolKey, symbolKey);
        return symbolGeometryMapper.selectOne(wrapper);
    }

    private List<SymbolGeometry> getSymbolGeometryList(Long projectId) {
        LambdaQueryWrapper<SymbolGeometry> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SymbolGeometry::getProjectId, projectId);
        return symbolGeometryMapper.selectList(wrapper);
    }

    private List<ShapeStyle> getShapeStyleList(Long projectId) {
        LambdaQueryWrapper<ShapeStyle> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ShapeStyle::getProjectId, projectId);
        return shapeStyleMapper.selectList(wrapper);
    }

    private List<FuseColor> getFuseColorList(Long projectId) {
        LambdaQueryWrapper<FuseColor> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FuseColor::getProjectId, projectId);
        return fuseColorMapper.selectList(wrapper);
    }
}
