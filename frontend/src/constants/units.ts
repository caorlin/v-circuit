/**
 * 画布单位与物理单位的换算 —— 前后端共享口径，改一处必须同步。
 *
 * <p>后端 `LayoutConstants` 的注释即本口径：「25mm × 4 单位/mm」「26mm × 4 单位/mm」。
 * 画布 1 单位 = 0.25mm；导出 SVG 时根节点按毫米标注（见 `utils/svg-export.ts`），
 * 于是「1 单位」在 Illustrator 里也等于 0.25mm。
 *
 * <p>符号表里的线宽/描边都是 **pt**（1pt = 25.4/72 mm），落到画布要乘 {@link PT_TO_UNIT}：
 * 直接写 1 只有 0.71pt，量出来会比规范细一圈。
 */

/** 1mm = 4 画布单位 */
export const UNITS_PER_MM = 4

/** 1pt = 25.4/72 mm → 1pt ≈ 1.411 画布单位 */
export const PT_TO_UNIT = (25.4 / 72) * UNITS_PER_MM

/** 把 pt 值换算成画布单位 */
export function ptToUnit(pt: number): number {
  return pt * PT_TO_UNIT
}
