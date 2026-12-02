package com.forcartech.model.dto.graph.x6;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * AntV X6 节点。
 *
 * @author zyj
 * @date 2026/9/15
 * @description shape 用 String 而不是 enum：LLM 会输出 {@code circuit-Terminal} / {@code TOP} 之类变体，
 * 枚举会直接抛异常，归一化放在规则层（见 {@link #normalizeShape}）。
 * <p>{@link #size} 为可选：确定性布局引擎按框内文字宽度自适应算出并下发，
 * 前端优先用它渲染；AI 路径不产出（{@code null}），由 {@code @JsonInclude(NON_NULL)} 跳过，
 * 避免产物里出现无意义的 {@code "size":null}。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record X6Node(String id, String shape, String label, X6Position position,
                     @JsonInclude(JsonInclude.Include.NON_NULL) X6Size size, X6Ports ports,
                     @JsonInclude(JsonInclude.Include.NON_NULL) String groupId,
                     @JsonInclude(JsonInclude.Include.NON_NULL) Integer band) {

    /**
     * 兜底 {@code ports}：绞接点、保险丝盒等无端口节点常常整个省略 {@code ports} 字段，
     * 而校验器、评分器、差异比对都是直接链式调用 {@code node.ports().items()}，
     * 不兜底会直接 NPE 把整次校验炸掉。
     */
    public X6Node {
        ports = ports == null ? new X6Ports(List.of()) : ports;
    }

    /**
     * 兼容构造：不携带 {@code groupId} / {@code band} 的旧调用点。
     *
     * <p>两个新字段都是<b>可选</b>的布局元数据：{@code groupId} 标记「同一逻辑分组」（如拆分出的
     * 绞接点圆点组），{@code band} 记录语义带（0 电源 / 1 信号 / 2 接地）。缺失时（AI 路径 /
     * 历史数据）行为与改动前完全一致，交由 {@code @JsonInclude(NON_NULL)} 跳过序列化。
     */
    public X6Node(String id, String shape, String label, X6Position position,
                  X6Size size, X6Ports ports) {
        this(id, shape, label, position, size, ports, null, null);
    }

    /** shape 归一化别名 → 规范值。未命中时返回小写去空的原值。 */
    public static String normalizeShape(String rawShape) {
        if (rawShape == null) {
            return "";
        }
        String key = rawShape.trim().toLowerCase(Locale.ROOT)
                .replace('_', '-')
                .replace(" ", "");
        return switch (key) {
            case "circuit-terminal", "circuitterminal", "terminal", "docking-plugin", "dockingplugin" -> "circuit-terminal";
            case "circuit-component", "circuitcomponent", "component", "node" -> "circuit-component";
            case "circuit-component-incomplete", "component-incomplete", "incomplete" -> "circuit-component-incomplete";
            case "circuit-ground", "circuitground", "ground" -> "circuit-ground";
            case "circle", "hinge", "hinge-point" -> "circle";
            case "fuse-box", "fusebox", "fuse" -> "fuse-box";
            // 电源节点：circuit-harness 是 2026-09-23 改名前的旧 shape，已存图 JSON 里仍是它，
            // 归一化到新名，让按 shape 分支的校验/打分对老图继续生效
            case "circuit-power", "circuitpower", "power", "circuit-harness", "harness" -> "circuit-power";
            default -> key;
        };
    }

    /**
     * 端口分组归一化：{@code TOP} / {@code Top } → {@code top}。
     */
    public static String normalizeGroup(String rawGroup) {
        return rawGroup == null ? "" : rawGroup.trim().toLowerCase(Locale.ROOT);
    }

    public String normalizedShape() {
        return normalizeShape(shape);
    }

    public List<X6PortItem> portItems() {
        return ports().items();
    }

    /**
     * 对接插件 id 的插件标识：去掉末尾 {@code _<pin>} 段，如 {@code IC90M_IC90F_1} → {@code IC90M_IC90F}。
     *
     * @return 无法识别为插件 id 时返回 null（调用方应跳过分组校验）
     */
    public String pluginGroupKey() {
        if (id == null) {
            return null;
        }
        int idx = id.lastIndexOf('_');
        if (idx <= 0 || idx == id.length() - 1) {
            return null;
        }
        String pin = id.substring(idx + 1);
        return pin.chars().allMatch(Character::isDigit) ? id.substring(0, idx) : null;
    }

    /**
     * 插件 id 末尾 pin 段；无法识别时返回 null。
     */
    public Integer pluginPin() {
        String key = pluginGroupKey();
        if (key == null) {
            return null;
        }
        try {
            return Integer.valueOf(id.substring(key.length() + 1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 按边端点引用的 port 值定位端口条目。
     *
     * @author zyj
     * @date 2026/9/15
     * @description 前端会对重复端口 id 追加 {@code -N} 去重，故做三级匹配：精确 → 去序号后缀 → 唯一前缀。
     * 校验器（rule 5）与评分器（definition 覆盖）共用同一实现，避免规则漂移。
     * @param portId 边端点 {@code port} 的值
     * @return 未命中返回 {@link Optional#empty()}
     */
    public Optional<X6PortItem> findPort(String portId) {
        if (portId == null || portId.isBlank()) {
            return Optional.empty();
        }
        List<X6PortItem> items = ports().items();
        for (X6PortItem item : items) {
            if (item != null && portId.equals(item.id())) {
                return Optional.of(item);
            }
        }
        String base = portId.replaceAll("-\\d+$", "");
        if (!base.equals(portId)) {
            for (X6PortItem item : items) {
                if (item != null && base.equals(item.id())) {
                    return Optional.of(item);
                }
            }
        }
        // 前缀匹配兜底：仅在唯一命中时采纳，避免 CN17_2 误配 CN17_21
        List<X6PortItem> prefixHits = new ArrayList<>();
        for (X6PortItem item : items) {
            if (item == null || item.id() == null || item.id().isBlank()) {
                continue;
            }
            if (item.id().startsWith(portId) || portId.startsWith(item.id())) {
                prefixHits.add(item);
            }
        }
        return prefixHits.size() == 1 ? Optional.of(prefixHits.get(0)) : Optional.empty();
    }
}
