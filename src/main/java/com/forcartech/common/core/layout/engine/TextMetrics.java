package com.forcartech.common.core.layout.engine;

/**
 * 文本宽度估算（确定性，不依赖本机字体）。
 *
 * @author zyj
 * @date 2026/9/16
 * @description
 * <p><b>为什么不用 {@code java.awt.FontMetrics}</b>：它依赖本机安装的字体，
 * 同一份输入在不同机器/容器上会算出不同宽度，破坏「同一输入永远产出逐字节相同 JSON」
 * 的确定性承诺；无头环境还容易踩 AWT 初始化问题。
 *
 * <p><b>取值口径与前端同源</b>：前端 {@code utils/svg-export.ts} 的 {@code textWidth()}
 * 用「{@code charCodeAt(i) > 255 ? fontSize : fontSize * 0.62}」估算，这里保持一致 ——
 * 两端算出的宽度必须能对上，否则后端按 A 宽度撑开的框，前端按 B 宽度渲染仍会叠字。
 * <b>改一处必须同步另一处。</b>
 *
 * <p>准确性说明：CJK 汉字在常见无衬线字体里正好占 1 em，故 1:1 计；ASCII 取 0.62 em
 * 是「数字 0.556 / 大写 0.66 / 小写 0.52」的折中值，对 {@code CN10-4} 这类针脚号偏保守，
 * 偏保守是刻意的 —— 宁可框略宽，不可文字相压。
 */
public final class TextMetrics {

    /** ASCII 字符相对字号的宽度比例 */
    private static final double ASCII_RATIO = 0.62;

    private TextMetrics() {
    }

    /**
     * 估算文本渲染宽度（px）。
     *
     * @param text     文本，null / 空串返回 0
     * @param fontSize 字号（px）
     * @return 估算宽度；非 ASCII 记 {@code fontSize}，ASCII 记 {@code fontSize * 0.62}
     */
    public static double width(String text, double fontSize) {
        if (text == null || text.isEmpty() || fontSize <= 0) {
            return 0;
        }
        double width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += text.charAt(i) > 255 ? fontSize : fontSize * ASCII_RATIO;
        }
        return width;
    }

    /**
     * 取多个文本中最宽的一个（null / 空串按 0 处理）。
     */
    public static double maxWidth(double fontSize, String... texts) {
        double max = 0;
        if (texts == null) {
            return 0;
        }
        for (String text : texts) {
            max = Math.max(max, width(text, fontSize));
        }
        return max;
    }
}
