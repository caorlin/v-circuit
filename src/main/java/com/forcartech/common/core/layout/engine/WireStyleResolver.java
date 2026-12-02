package com.forcartech.common.core.layout.engine;

import com.forcartech.common.core.color.WireColorResolver;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 线色编码 → 中文名 / CSS 颜色，以及导线中文标签拼装。
 *
 * @author zyj
 * @date 2026/9/16
 * @description
 * <p>此前线色映射只存在于技能文档 {@code SKILL.md} 的表格里、由模型负责翻译；
 * 坐标与样式改由后端确定性产出后，这张表必须落到代码里。
 * <p>编码表与 {@code SKILL.md}「线色映射」一节逐行对齐，改动需同步文档。
 * <p>未识别的编码统一回落 {@link #UNKNOWN_CSS}，且中文名保留原始编码，
 * 便于前端一眼看出是哪条数据出了问题。
 */
public final class WireStyleResolver {

    /** 未识别编码的兜底颜色 */
    public static final String UNKNOWN_CSS = "#333333";

    /** 双色编码的分隔符：外层 / 内层 */
    private static final String DUAL_SEPARATOR = "/";

    /** hex 直通：#RGB / #RRGGBB / 0xRRGGBB（归一化后已全小写） */
    private static final Pattern HEX_PATTERN =
            Pattern.compile("^(#([0-9a-f]{3}|[0-9a-f]{6})|0x[0-9a-f]{6})$");

    /**
     * 数据库字典解析器（运行时唯一真源）。由 {@link WireColorResolver} 在初始化时绑定；
     * 无 Spring 环境（单测）下为 null，此时回落到内置兜底表。
     */
    private static volatile WireColorResolver resolver;

    /**
     * 绑定数据库字典解析器。出图时优先走字典，未命中再回退 {@link #COLOR_TABLE}。
     *
     * @param r 解析器实例（为 null 时回落内置兜底表）
     */
    public static void bindResolver(WireColorResolver r) {
        resolver = r;
    }

    /**
     * 编码 → [中文名, CSS]。
     *
     * <p>查询前统一转小写，因此 {@code Sb} 与 {@code sb} 等价；用 {@link LinkedHashMap}
     * 只为让表意与文档顺序一致，查询本身不依赖顺序。
     */
    private static final Map<String, String[]> COLOR_TABLE = new LinkedHashMap<>();

    static {
        // 与 SKILL.md「线色映射」表保持一致
        COLOR_TABLE.put("p", new String[]{"粉色", "#FF69B4"});
        COLOR_TABLE.put("b", new String[]{"黑色", "#000000"});
        COLOR_TABLE.put("r", new String[]{"红色", "#CC0000"});
        COLOR_TABLE.put("g", new String[]{"绿色", "#00CC00"});
        COLOR_TABLE.put("o", new String[]{"橙色", "#FF8800"});
        COLOR_TABLE.put("sb", new String[]{"天蓝色", "#87CEEB"});
        COLOR_TABLE.put("y", new String[]{"黄色", "#CCCC00"});
        COLOR_TABLE.put("lg", new String[]{"浅绿色", "#90EE90"});
        COLOR_TABLE.put("v", new String[]{"紫色", "#9932CC"});
        COLOR_TABLE.put("gr", new String[]{"灰色", "#888888"});
        COLOR_TABLE.put("l", new String[]{"蓝色", "#0033CC"});
        COLOR_TABLE.put("br", new String[]{"棕色", "#8B4513"});
        COLOR_TABLE.put("w", new String[]{"白色", "#CCCCCC"});
    }

    private WireStyleResolver() {
    }

    /**
     * 解析后的线色。
     *
     * @param outerName 外层中文名
     * @param outerCss  外层 CSS
     * @param innerName 内层中文名，单色线为 null
     * @param innerCss  内层 CSS，单色线为 null
     */
    public record Resolved(String outerName, String outerCss, String innerName, String innerCss) {

        /** 是否双色线 */
        public boolean dual() {
            return innerCss != null;
        }
    }

    /**
     * 解析线色编码（按通用模板字典）。
     *
     * @param colorCode 单色如 {@code "L"}，双色如 {@code "P/L"}（外层/内层）；可为空
     * @return 永不为 null
     */
    public static Resolved resolve(String colorCode) {
        return resolve(colorCode, null);
    }

    /**
     * 解析线色编码（按车型字典，未命中回落通用模板与内置兜底表）。
     *
     * @param colorCode     单色如 {@code "L"}，双色如 {@code "P/L"}（外层/内层）；可为空
     * @param vehicleModelId 车型ID，为空按通用模板
     * @return 永不为 null
     */
    public static Resolved resolve(String colorCode, Long vehicleModelId) {
        String raw = colorCode == null ? "" : colorCode.trim();
        if (raw.isEmpty()) {
            return new Resolved(raw, UNKNOWN_CSS, null, null);
        }
        int idx = raw.indexOf(DUAL_SEPARATOR);
        if (idx < 0) {
            String[] outer = lookup(raw, vehicleModelId);
            return new Resolved(outer[0], outer[1], null, null);
        }
        String[] outer = lookup(raw.substring(0, idx), vehicleModelId);
        String[] inner = lookup(raw.substring(idx + 1), vehicleModelId);
        return new Resolved(outer[0], outer[1], inner[0], inner[1]);
    }

    /**
     * 拼装导线上显示的中文标签（按通用模板字典）。
     *
     * <p>单色 {@code "蓝色 0.35"}；双色 {@code "粉色/蓝色 0.35"}。
     * 线径为空时只输出颜色名，不带尾随空格。
     *
     * @param colorCode 线色编码
     * @param area      截面积（线径），可为 null
     */
    public static String label(String colorCode, BigDecimal area) {
        return label(colorCode, area, null);
    }

    /**
     * 拼装导线上显示的中文标签（按车型字典）。
     *
     * @param colorCode      线色编码
     * @param area           截面积（线径），可为 null
     * @param vehicleModelId 车型ID，为空按通用模板
     */
    public static String label(String colorCode, BigDecimal area, Long vehicleModelId) {
        Resolved resolved = resolve(colorCode, vehicleModelId);
        StringBuilder sb = new StringBuilder();
        if (resolved.dual()) {
            sb.append(resolved.outerName()).append(DUAL_SEPARATOR).append(resolved.innerName());
        } else {
            sb.append(resolved.outerName());
        }
        String areaText = formatArea(area);
        if (!areaText.isEmpty()) {
            sb.append(' ').append(areaText);
        }
        return sb.toString();
    }

    /**
     * 线径格式化：去掉无意义的尾随零（{@code 0.50 → 0.5}、{@code 1.00 → 1}）。
     *
     * @return 空值返回空串
     */
    public static String formatArea(BigDecimal area) {
        if (area == null) {
            return "";
        }
        BigDecimal stripped = area.stripTrailingZeros();
        // stripTrailingZeros 对 100 会得到 1E+2，toPlainString 再还原为 100
        return stripped.toPlainString();
    }

    /**
     * 查表；优先走数据库字典（先车型、再通用模板），未命中回落内置兜底表，
     * 再不济以 hex 直通 / 兜底色收尾。
     */
    private static String[] lookup(String code, Long vehicleModelId) {
        String key = code == null ? "" : code.trim().toLowerCase(Locale.ROOT);
        // 1) 优先走数据库字典（运行时唯一真源）
        if (resolver != null) {
            WireColorResolver.ColorInfo info = resolver.lookupBaseColor(key, vehicleModelId);
            if (info != null) {
                return new String[]{info.nameZh(), info.cssHex()};
            }
        }
        // 2) 内置兜底表（无 Spring 环境 / 字典未覆盖时）
        String[] hit = COLOR_TABLE.get(key);
        if (hit != null) {
            return hit;
        }
        // 3) hex 直通兜底（保证 hex 线色出图不崩）
        if (HEX_PATTERN.matcher(key).matches()) {
            return new String[]{key, key};
        }
        return new String[]{code == null ? "" : code.trim(), UNKNOWN_CSS};
    }
}
