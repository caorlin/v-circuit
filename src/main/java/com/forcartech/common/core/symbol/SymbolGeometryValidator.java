package com.forcartech.common.core.symbol;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 符号几何白名单校验（与前端 {@code src/components/nodes/symbolElement.ts} 的
 * {@code ALLOWED_TAGS} / {@code ALLOWED_ATTRS} 同源，改动必须两边一起改）。
 *
 * <p>前端把 SVG 解析成几何时已净化过一遍，这里是<b>服务端闸门</b>：宁可拒绝，
 * 也不存可疑几何 —— 渲染端拿到非法几何会整份回落内置符号，等于白存。
 *
 * <p><b>为什么手工遍历 Map/List 而不用 Hutool 的 {@code getJSONObject} /
 * {@code getJSONArray}</b>：{@code @RequestBody Object} 由 Jackson 反序列化成
 * {@code LinkedHashMap}/{@code ArrayList}，而 Hutool 的取值方法在遇到「该字段是
 * 字符串/数组而不是对象」时会走隐式转换并<b>抛 JSONException</b>，把本该 40000 的
 * 参数问题变成 50000。{@code JSONObject} 本身实现 {@code Map}、{@code JSONArray}
 * 实现 {@code List}，所以按 {@code Map}/{@code List} 读能同时吃下两种来源。
 *
 * @author zyj
 * @date 2026/9/28
 * @description 符号几何（viewBox + 图元清单）的服务端白名单校验与归一化。
 */
public final class SymbolGeometryValidator {

    /**
     * 可重绘符号登记键白名单（与前端 {@code symbolRegistry.ts} 的 REGISTRY 键一致）。
     * <p>{@code circuit-wire}（连线）与 {@code fuse_box} / {@code circuit-power} 不是可重绘
     * 符号键（连线样式走 {@code save/shape/style}、保险丝盒/电源框不开放重绘），不接受。
     */
    private static final Set<String> SYMBOL_KEYS = Set.of(
            "circuit-component", "circuit-power-box", "circuit-component-incomplete", "circuit-ground",
            "circuit-terminal", "circuit-twisted", "circuit-relay", "fuse");

    /** 图元标签白名单 */
    private static final Set<String> TAGS = Set.of(
            "path", "rect", "circle", "ellipse", "line", "polyline", "polygon", "text");

    /** 属性白名单（一律 kebab-case；事件属性 on*、href、style 均不在列） */
    private static final Set<String> ATTRS = Set.of(
            "x", "y", "width", "height", "rx", "ry", "cx", "cy", "r", "x1", "y1", "x2", "y2",
            "points", "d", "dx", "dy", "fill", "stroke", "stroke-width", "stroke-linecap",
            "stroke-linejoin", "stroke-dasharray", "stroke-dashoffset", "stroke-miterlimit",
            "stroke-opacity", "fill-opacity", "fill-rule", "paint-order", "opacity",
            "vector-effect", "font-size", "font-weight", "font-family", "text-anchor",
            "dominant-baseline", "letter-spacing", "transform", "class");

    /** {@code class} 仅允许这两个值（画布 hover 高亮依赖 comp-body / node-body） */
    private static final Set<String> CLASS_VALUES = Set.of("comp-body", "node-body");

    /**
     * {@code d} / {@code points} 允许出现的字符（与前端 {@code GENERIC_RE} 同源：
     * 不含 {@code + ; :} 与引号，避免拼出第二个属性或表达式）。
     */
    private static final Pattern GEOMETRY_VALUE = Pattern.compile("^[A-Za-z0-9 ,.%#()\\-]+$");

    private static final int MAX_ELEMENTS = 200;
    private static final int MAX_VALUE_CHARS = 8000;
    private static final int MAX_PACKAGE_CHARS = 64 * 1024;
    private static final double MAX_VIEWBOX = 4096d;

    private SymbolGeometryValidator() {
    }

    /**
     * 校验并归一化几何。
     *
     * <p>之所以「校验」与「取 JSON 串」合成一步：{@code geometry} 允许传同构 JSON 串，
     * 若调用方自行 {@code JSONUtil.toJsonStr(request.getGeometry())}，字符串形态会被
     * <b>二次转义</b>（存进去的是一段带引号的 JSON 字面量而非 JSON 对象）。这里统一由
     * 校验结果带出规范化 JSON，调用方直接落库即可。
     *
     * @param geometry 几何：对象（Map）或同构 JSON 串
     * @return {@code reason != null} 表示校验失败；否则 {@code json} 为可直接入库的规范化 JSON
     */
    public static Result check(Object geometry) {
        Map<?, ?> root = asObject(geometry);
        if (root == null) {
            return fail("几何格式不正确");
        }
        Map<?, ?> viewBox = asMap(value(root, "viewBox"));
        Double width = asNumber(value(viewBox, "width"));
        Double height = asNumber(value(viewBox, "height"));
        if (width == null || height == null
                || !(width > 0 && width <= MAX_VIEWBOX && height > 0 && height <= MAX_VIEWBOX)) {
            return fail("viewBox 缺失或超出范围（0~4096）");
        }
        if (!(value(root, "elements") instanceof List<?> elements)
                || elements.isEmpty() || elements.size() > MAX_ELEMENTS) {
            return fail("图元数量超出限制（1~200）");
        }
        for (int i = 0; i < elements.size(); i++) {
            Map<?, ?> element = asMap(elements.get(i));
            if (element == null) {
                return fail("elements[" + i + "] 不是对象");
            }
            String tag = asText(value(element, "tag"));
            if (tag == null || !TAGS.contains(tag)) {
                return fail("elements[" + i + "].tag「" + tag + "」不在允许的 8 个标签内");
            }
            Map<?, ?> attrs = asMap(value(element, "attrs"));
            if (attrs == null) {
                return fail("elements[" + i + "].attrs 缺失");
            }
            for (Map.Entry<?, ?> attr : attrs.entrySet()) {
                String key = String.valueOf(attr.getKey());
                Object raw = attr.getValue();
                if (!ATTRS.contains(key)) {
                    return fail("elements[" + i + "].attrs." + key + " 不在属性白名单");
                }
                if (!(raw instanceof String) && !(raw instanceof Number)) {
                    return fail("elements[" + i + "].attrs." + key + " 不是字符串/数字");
                }
                String attrValue = String.valueOf(raw);
                if (attrValue.length() > MAX_VALUE_CHARS) {
                    return fail("elements[" + i + "].attrs." + key + " 取值过长");
                }
                if (("d".equals(key) || "points".equals(key))
                        && !GEOMETRY_VALUE.matcher(attrValue).matches()) {
                    return fail("elements[" + i + "].attrs." + key
                            + " 含被禁字符（只允许字母 数字 空格 , . % # ( ) -）");
                }
                if ("font-family".equals(key)
                        && (attrValue.contains("\"") || attrValue.contains("'"))) {
                    return fail("elements[" + i + "].attrs." + key + " 不该含引号");
                }
                if ("class".equals(key) && !CLASS_VALUES.contains(attrValue)) {
                    return fail("elements[" + i + "].attrs.class 只允许 comp-body / node-body");
                }
            }
            String text = asText(value(element, "text"));
            if (text != null && (text.contains("<") || text.contains(">") || text.contains("&"))) {
                return fail("elements[" + i + "].text 含非法字符（< > &）");
            }
        }
        String json = JSONUtil.toJsonStr(root);
        if (json.length() > MAX_PACKAGE_CHARS) {
            return fail("几何过大（上限 64KB）");
        }
        return new Result(json, null);
    }

    /**
     * 符号登记键校验。
     *
     * @param symbolKey 前端 {@code symbolRegistry} 的登记键
     * @return null 表示通过；否则返回可直接展示的中文原因
     */
    public static String validateSymbolKey(String symbolKey) {
        if (StrUtil.isBlank(symbolKey)) {
            return "符号键不能为空";
        }
        if (!SYMBOL_KEYS.contains(symbolKey)) {
            return "符号键「" + symbolKey + "」不是可重绘符号";
        }
        return null;
    }

    private static Result fail(String reason) {
        return new Result(null, reason);
    }

    /**
     * 取出几何对象：支持对象形态（Jackson 的 {@code LinkedHashMap} / Hutool 的
     * {@code JSONObject}）与同构 JSON 串形态。
     */
    private static Map<?, ?> asObject(Object geometry) {
        if (geometry instanceof Map<?, ?> map) {
            return map;
        }
        if (geometry instanceof String text && JSONUtil.isTypeJSON(text)) {
            try {
                return asMap(JSONUtil.parseObj(text));
            } catch (Exception e) {
                // JSON 串解析失败 → 与「非对象」同义，交给调用方按 40000 处理
                return null;
            }
        }
        return null;
    }

    private static Map<?, ?> asMap(Object value) {
        return value instanceof Map<?, ?> map ? map : null;
    }

    private static Object value(Map<?, ?> map, String key) {
        return map == null ? null : map.get(key);
    }

    private static String asText(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    /** 数值口径宽松（{@code 60} 与 {@code "60"} 同义），非数值返回 null */
    private static Double asNumber(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text && StrUtil.isNotBlank(text)) {
            try {
                return Double.valueOf(text.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * 校验结果：{@code reason == null} 为通过，此时 {@code json} 是可直接入库的规范化 JSON。
     */
    public record Result(String json, String reason) {

        public boolean ok() {
            return reason == null;
        }
    }
}
