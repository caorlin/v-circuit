package com.forcartech.common.core.color;

import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.core.util.StrUtil;
import com.forcartech.mapper.circuit.DictWireColorAliasMapper;
import com.forcartech.mapper.circuit.DictWireColorMapper;
import com.forcartech.model.entity.DictWireColor;
import com.forcartech.model.entity.DictWireColorAlias;
import com.forcartech.common.core.layout.engine.WireStyleResolver;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 线色编码解析器：数据库字典为唯一真源。
 *
 * <p><b>车型维度</b>：字典按车型隔离，{@code vehicle_model_id = 0} 为通用模板。
 * 解析优先级为「车型字典 → 通用模板 → {@link WireStyleResolver} 内置兜底表 → hex/UNMAPPED」；
 * 车型行可覆盖同名色码的色值与别名，{@code enabled=0} 表示该车型下线此色。
 *
 * <p><b>解析顺序（顺序很重要）</b>：
 * <ol>
 *   <li>null/空白 → {@link WireColorStatus#EMPTY}；</li>
 *   <li>归一化：trim → 全角转半角 → 去空格 → 小写；</li>
 *   <li>hex 直通（#RGB/#RRGGBB/0xRRGGBB）→ {@code MAPPED}，css 直接用该值；</li>
 *   <li>整串查别名表，命中 → 单色 {@code MAPPED}（必须在切分之前，避免 light-green 被误切）；</li>
 *   <li>未命中再按分隔符切段（/ \ | , ， 、 -）；</li>
 *   <li>段数：0 → UNMAPPED；1 → 单色；2 → 双色（左外右内）；≥3 → UNMAPPED 并打 WARN；</li>
 *   <li>每段查别名表，全部命中 → MAPPED，任一未命中 → 整条 UNMAPPED；</li>
 *   <li>UNMAPPED 时 css 仍给兜底值 {@link #UNKNOWN_CSS}，但 status 必须是 UNMAPPED。</li>
 * </ol>
 *
 * <p><b>性能</b>：导入是批量的，不能每条查库。字典在首次使用时全量加载进内存
 * （{@link ConcurrentHashMap}），并提供 {@link #refresh()} 供字典变更后刷新。
 * 解析器支持「从 Map 直接注入」，因此单测可以不启 Spring 直接 {@code new} 出来测。
 *
 * @author zyj
 * @date 2026/9/16
 * @description 取代 WireStyleResolver 中硬编码的查表逻辑；后者在字典未命中时回退到内置兜底表。
 */
@Slf4j
@Component
public class WireColorResolver {

    /** 未识别编码的兜底颜色（与 WireStyleResolver.UNKNOWN_CSS 保持一致） */
    public static final String UNKNOWN_CSS = "#333333";

    /** 双色分隔符集合（归一化后的半角形式） */
    private static final Set<Character> SEPARATORS = Set.of('/', '\\', '|', ',', '，', '、', '-');

    /** hex 直通：#RGB / #RRGGBB / 0xRRGGBB（归一化后已全小写） */
    private static final Pattern HEX_PATTERN =
            Pattern.compile("^(#([0-9a-f]{3}|[0-9a-f]{6})|0x[0-9a-f]{6})$");

    /** 通用模板的车型ID */
    public static final long TEMPLATE_MODEL_ID = 0L;

    /**
     * 车型ID → 该车型的生效字典（已合并通用模板）。
     * 快照通过 volatile 整体替换，读线程不会看到半成品。
     */
    private volatile Map<Long, ModelDict> dictByModel = Map.of();

    private final DictWireColorMapper colorMapper;
    private final DictWireColorAliasMapper aliasMapper;

    /**
     * Spring 构造：自动注入 Mapper，并立即加载字典 + 绑定到 WireStyleResolver。
     *
     * <p>类里有两个 public 构造器（下面还有一个测试用的），Spring 无法推断用哪个，
     * 会退回去找无参构造器然后启动崩（No default constructor found，单测抓不到）——
     * 多构造器时必须显式 @Autowired 指定注入入口。注意 Lombok @RequiredArgsConstructor
     * 解决不了这个场景：它只是再生成一个构造器，构造器越多 Spring 越拿不准。
     */
    @Autowired
    public WireColorResolver(DictWireColorMapper colorMapper, DictWireColorAliasMapper aliasMapper) {
        this.colorMapper = colorMapper;
        this.aliasMapper = aliasMapper;
        refresh();
        // 绑定到静态出图解析器：出图时优先走数据库字典，未命中再回退内置兜底表
        WireStyleResolver.bindResolver(this);
    }

    /**
     * 显式启动期绑定点：Spring 容器刷新完成、本 Bean 初始化后，
     * 立即把解析器重新绑定到 {@link WireStyleResolver} 的静态 holder。
     * 与构造器里的绑定幂等，确保「第一次出图前」字典一定就位；
     * 即使构造器因异常未执行，这里也会兜底绑定。
     */
    @PostConstruct
    public void bindOnStartup() {
        WireStyleResolver.bindResolver(this);
    }

    /**
     * 测试构造：直接注入内存 Map，不依赖 Spring / 数据库。
     *
     * @param aliasToCode 归一化别名 → 基色色码（小写）
     * @param codeToInfo  基色色码（小写）→ 色值信息
     */
    public WireColorResolver(Map<String, String> aliasToCode, Map<String, ColorInfo> codeToInfo) {
        this.colorMapper = null;
        this.aliasMapper = null;
        // 只备一份词典且挂在模板下：任何车型查不到自己的快照时都会回落到它
        this.dictByModel = Map.of(TEMPLATE_MODEL_ID, new ModelDict(
                new ConcurrentHashMap<>(aliasToCode), new ConcurrentHashMap<>(codeToInfo)));
    }

    /**
     * 测试构造：直接注入按车型分组的字典快照，不依赖 Spring / 数据库。
     *
     * @param dictByModel 车型ID → 生效字典（须包含 {@link #TEMPLATE_MODEL_ID} 模板）
     */
    WireColorResolver(Map<Long, ModelDict> dictByModel) {
        this.colorMapper = null;
        this.aliasMapper = null;
        this.dictByModel = Map.copyOf(dictByModel);
    }

    /**
     * 重新从数据库加载字典到内存。字典变更（增别名/改色值/停用）后由维护接口手动触发。
     * 无 Mapper（测试构造）时直接返回，保留注入的 Map。
     */
    public synchronized void refresh() {
        if (colorMapper == null || aliasMapper == null) {
            return;
        }
        try {
            // 不过滤 enabled：车型行 enabled=0 表示「本车型下线该继承色」，
            // 必须读出来才能从合并结果里移除；通用模板侧再自行过滤。
            List<DictWireColor> colors = colorMapper.selectList(new LambdaQueryWrapper<>());
            List<DictWireColorAlias> aliases = aliasMapper.selectList(new LambdaQueryWrapper<>());
            Map<Long, ModelDict> snapshot = buildSnapshot(colors, aliases);
            this.dictByModel = snapshot;
            ModelDict template = snapshot.getOrDefault(TEMPLATE_MODEL_ID, ModelDict.EMPTY);
            log.info("线色字典已加载：通用模板基色 {} 个、别名 {} 个，车型 {} 个",
                    template.codeToInfo().size(), template.aliasToCode().size(),
                    Math.max(0, snapshot.size() - 1));
        } catch (Exception e) {
            // 字典表尚未创建等异常不应阻断应用启动；此时回落到 WireStyleResolver 内置兜底表
            log.error("线色字典加载失败，出图将回退内置兜底表", e);
        }
    }

    /**
     * 按车型合并字典：先建通用模板，再逐车型复制模板并套用本车型的覆盖行。
     *
     * <p>覆盖规则：同 color_code 覆盖中文名与色值；enabled=0 表示该车型下线此色（从结果移除）；
     * 同 alias 覆盖指向；别名被逻辑删除即回落模板（查询本身已过滤 is_delete=0）。
     *
     * @param colors  基色全量行（含 enabled=0）
     * @param aliases 别名全量行
     * @return 车型ID → 生效字典；单车型合并失败时记日志并跳过，由查询侧回落模板
     */
    static Map<Long, ModelDict> buildSnapshot(List<DictWireColor> colors, List<DictWireColorAlias> aliases) {
        Map<String, ColorInfo> templateCodes = new HashMap<>();
        Map<String, String> templateAliases = new HashMap<>();
        Set<Long> modelIds = new LinkedHashSet<>();

        for (DictWireColor c : colors == null ? List.<DictWireColor>of() : colors) {
            long modelId = modelIdOf(c == null ? null : c.getVehicleModelId());
            if (modelId != TEMPLATE_MODEL_ID) {
                modelIds.add(modelId);
                continue;
            }
            if (c == null || !isEnabled(c) || StrUtil.isBlank(c.getColorCode())
                    || StrUtil.isBlank(c.getCssHex())) {
                continue;
            }
            templateCodes.put(c.getColorCode().toLowerCase(Locale.ROOT),
                    new ColorInfo(c.getNameZh(), c.getCssHex()));
        }
        for (DictWireColorAlias a : aliases == null ? List.<DictWireColorAlias>of() : aliases) {
            long modelId = modelIdOf(a == null ? null : a.getVehicleModelId());
            if (modelId != TEMPLATE_MODEL_ID) {
                modelIds.add(modelId);
                continue;
            }
            if (a == null || StrUtil.isBlank(a.getAlias()) || StrUtil.isBlank(a.getColorCode())) {
                continue;
            }
            templateAliases.put(a.getAlias().toLowerCase(Locale.ROOT),
                    a.getColorCode().toLowerCase(Locale.ROOT));
        }

        Map<Long, ModelDict> result = new HashMap<>();
        result.put(TEMPLATE_MODEL_ID, new ModelDict(templateAliases, templateCodes));

        for (Long modelId : modelIds) {
            try {
                Map<String, ColorInfo> codes = new HashMap<>(templateCodes);
                Map<String, String> aliasMap = new HashMap<>(templateAliases);
                for (DictWireColor c : colors) {
                    if (c == null || modelIdOf(c.getVehicleModelId()) != modelId
                            || StrUtil.isBlank(c.getColorCode())) {
                        continue;
                    }
                    String code = c.getColorCode().toLowerCase(Locale.ROOT);
                    if (!isEnabled(c)) {
                        codes.remove(code);
                    } else if (StrUtil.isNotBlank(c.getCssHex())) {
                        codes.put(code, new ColorInfo(c.getNameZh(), c.getCssHex()));
                    }
                }
                for (DictWireColorAlias a : aliases) {
                    if (a == null || modelIdOf(a.getVehicleModelId()) != modelId
                            || StrUtil.isBlank(a.getAlias()) || StrUtil.isBlank(a.getColorCode())) {
                        continue;
                    }
                    aliasMap.put(a.getAlias().toLowerCase(Locale.ROOT),
                            a.getColorCode().toLowerCase(Locale.ROOT));
                }
                result.put(modelId, new ModelDict(aliasMap, codes));
            } catch (Exception e) {
                // 单车型脏数据不能拖垮全量字典：跳过该车型，查询侧会回落到通用模板
                log.error("车型 {} 线色字典合并失败，已回落到通用模板", modelId, e);
            }
        }
        return result;
    }

    /**
     * 取车型的生效字典；无该车型快照时回落通用模板。
     */
    private ModelDict dictFor(Long vehicleModelId) {
        long modelId = modelIdOf(vehicleModelId);
        ModelDict dict = dictByModel.get(modelId);
        if (dict != null) {
            return dict;
        }
        ModelDict template = dictByModel.get(TEMPLATE_MODEL_ID);
        return template == null ? ModelDict.EMPTY : template;
    }

    private static long modelIdOf(Long vehicleModelId) {
        return vehicleModelId == null ? TEMPLATE_MODEL_ID : vehicleModelId;
    }

    private static boolean isEnabled(DictWireColor c) {
        return c.getEnabled() == null || c.getEnabled() == 1;
    }

    /**
     * 供 WireStyleResolver 出图时按段查基色（按通用模板字典）。命中返回色值信息，未命中返回 null。
     *
     * @param normalizedCodeOrAlias 已归一化的段（小写、无空格）
     */
    public ColorInfo lookupBaseColor(String normalizedCodeOrAlias) {
        return lookupBaseColor(normalizedCodeOrAlias, TEMPLATE_MODEL_ID);
    }

    /**
     * 供 WireStyleResolver 出图时按段查基色。命中返回色值信息，未命中返回 null。
     *
     * @param normalizedCodeOrAlias 已归一化的段（小写、无空格）
     * @param vehicleModelId        车型ID，为空按通用模板
     */
    public ColorInfo lookupBaseColor(String normalizedCodeOrAlias, Long vehicleModelId) {
        if (normalizedCodeOrAlias == null) {
            return null;
        }
        ModelDict dict = dictFor(vehicleModelId);
        String key = normalizedCodeOrAlias.toLowerCase(Locale.ROOT);
        String code = dict.aliasToCode().get(key);
        if (code == null) {
            code = key;
        }
        return dict.codeToInfo().get(code);
    }

    /**
     * 解析线色编码（按通用模板字典）。
     *
     * @param raw 原始线色值（可能为 null / 空白）
     * @return 解析结果，永不为 null
     */
    public WireColorParseResult resolve(String raw) {
        return resolve(raw, TEMPLATE_MODEL_ID);
    }

    /**
     * 解析线色编码。
     *
     * @param raw            原始线色值（可能为 null / 空白）
     * @param vehicleModelId 车型ID，为空按通用模板
     * @return 解析结果，永不为 null
     */
    public WireColorParseResult resolve(String raw, Long vehicleModelId) {
        WireColorParseResult r = new WireColorParseResult();
        r.setRaw(raw);

        if (CharSequenceUtil.isBlank(raw)) {
            r.setCode("");
            r.setStatus(WireColorStatus.EMPTY);
            r.setDual(false);
            r.setOuterCss(UNKNOWN_CSS);
            r.setOuterNameZh("");
            return r;
        }

        String norm = normalize(raw);
        r.setRaw(raw);

        // 3) hex 直通
        String hex = toHexIfHex(norm);
        if (hex != null) {
            r.setCode(norm);
            r.setStatus(WireColorStatus.MAPPED);
            r.setDual(false);
            r.setOuterCode(norm);
            r.setOuterCss(hex);
            r.setOuterNameZh(hex);
            return r;
        }

        // 4) 整串查别名（必须在切分之前）
        ColorInfo whole = lookupBaseColor(norm, vehicleModelId);
        if (whole != null) {
            r.setCode(resolveBaseCode(norm, vehicleModelId));
            r.setStatus(WireColorStatus.MAPPED);
            r.setDual(false);
            r.setOuterCode(resolveBaseCode(norm, vehicleModelId));
            r.setOuterCss(whole.cssHex());
            r.setOuterNameZh(whole.nameZh());
            return r;
        }

        // 5) 切分
        String[] segs = splitSegments(norm);

        // 6) 段数判定
        if (segs.length >= 3) {
            log.warn("线色编码段数异常（≥3），按未识别处理, raw={}, norm={}", raw, norm);
            return unmapped(r, norm);
        }
        if (segs.length == 1) {
            ColorInfo info = lookupBaseColor(segs[0], vehicleModelId);
            if (info != null) {
                r.setCode(resolveBaseCode(segs[0], vehicleModelId));
                r.setStatus(WireColorStatus.MAPPED);
                r.setDual(false);
                r.setOuterCode(resolveBaseCode(segs[0], vehicleModelId));
                r.setOuterCss(info.cssHex());
                r.setOuterNameZh(info.nameZh());
                return r;
            }
            return unmapped(r, norm);
        }

        // 双色：左=外层、右=内层
        ColorInfo outer = lookupBaseColor(segs[0], vehicleModelId);
        ColorInfo inner = lookupBaseColor(segs[1], vehicleModelId);
        if (outer != null && inner != null) {
            r.setCode(resolveBaseCode(segs[0], vehicleModelId) + "/" + resolveBaseCode(segs[1], vehicleModelId));
            r.setStatus(WireColorStatus.MAPPED);
            r.setDual(true);
            r.setOuterCode(resolveBaseCode(segs[0], vehicleModelId));
            r.setInnerCode(resolveBaseCode(segs[1], vehicleModelId));
            r.setOuterCss(outer.cssHex());
            r.setInnerCss(inner.cssHex());
            r.setOuterNameZh(outer.nameZh());
            r.setInnerNameZh(inner.nameZh());
            return r;
        }
        return unmapped(r, norm);
    }

    private WireColorParseResult unmapped(WireColorParseResult r, String norm) {
        r.setCode(norm);
        r.setStatus(WireColorStatus.UNMAPPED);
        r.setDual(false);
        r.setOuterCss(UNKNOWN_CSS);
        r.setOuterNameZh(r.getRaw() == null ? "" : r.getRaw().trim());
        return r;
    }

    private String resolveBaseCode(String norm, Long vehicleModelId) {
        String code = dictFor(vehicleModelId).aliasToCode().get(norm);
        return code != null ? code : norm;
    }

    /**
     * 归一化：trim → 全角转半角（／→/、＼→\、－→-、全角字母数字→半角）→ 去所有空格 → 小写。
     *
     * <p>对外可见：字典维护侧新增别名时必须用**同一个**归一化口径落库，
     * 否则「人工补了别名却依然解析不出来」—— 例如全角的 {@code Ｒ} 若只做小写会存成 {@code ｒ}，
     * 而解析 {@code Ｒ} 时查的是 {@code r}，永远命中不了。
     */
    public static String normalize(String raw) {
        String s = raw.trim();
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '　') {                       // 全角空格
                sb.append(' ');
            } else if (c >= '０' && c <= '９') {    // 全角数字
                sb.append((char) (c - '０' + '0'));
            } else if (c >= 'Ａ' && c <= 'Ｚ') {    // 全角大写
                sb.append((char) (c - 'Ａ' + 'A'));
            } else if (c >= 'ａ' && c <= 'ｚ') {    // 全角小写
                sb.append((char) (c - 'ａ' + 'a'));
            } else if (c == '／') {                 // 全角斜杠
                sb.append('/');
            } else if (c == '＼') {                 // 全角反斜杠
                sb.append('\\');
            } else if (c == '－') {                 // 全角连字符
                sb.append('-');
            } else {
                sb.append(c);
            }
        }
        return sb.toString().replace(" ", "").toLowerCase(Locale.ROOT);
    }

    private static String toHexIfHex(String norm) {
        if (!HEX_PATTERN.matcher(norm).matches()) {
            return null;
        }
        if (norm.startsWith("0x")) {
            return "#" + norm.substring(2);
        }
        return norm;
    }

    private static String[] splitSegments(String norm) {
        List<String> parts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < norm.length(); i++) {
            char c = norm.charAt(i);
            if (SEPARATORS.contains(c)) {
                parts.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        parts.add(cur.toString());
        return parts.toArray(new String[0]);
    }

    /**
     * 基色色值信息。
     *
     * @param nameZh 中文名
     * @param cssHex CSS 色值
     */
    public record ColorInfo(String nameZh, String cssHex) {
    }

    /**
     * 单个车型的生效字典快照。
     *
     * @param aliasToCode 归一化别名 → 基色色码（小写）
     * @param codeToInfo  基色色码（小写）→ 色值信息
     */
    public record ModelDict(Map<String, String> aliasToCode, Map<String, ColorInfo> codeToInfo) {

        static final ModelDict EMPTY = new ModelDict(Map.of(), Map.of());
    }
}
