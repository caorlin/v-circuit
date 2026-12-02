/**
 * 「至CAN系统原理图」转接符几何 —— 逐条照抄官方符号库 `symbols/electrical-symbols.svg`
 * 的转接符路径（提取自《电器符号.ai》岚图电路图开发标准）。
 *
 * 坐标系：取平移后的实际包围盒 `viewBox 0 0 68.03 8.5`（1 单位 = 1pt）。
 * 源路径位于用户坐标 x∈[690.84, 758.87]、y∈[367.80, 376.30]，
 * 故整体平移 `(-690.84, -367.80)`，path 只平移不改形状（不做手工重画）。
 *
 * 观感：一条带中央尖峰的长波浪线（转接符，标准 2 章 C-7）。与 LIN 转接符的区别：
 * 线宽 **1.08pt**（LIN 未设线宽 = 默认 1pt），且线端/线接 `stroke-linecap/linejoin = round`。
 * 色走 `{{stroke}}` 占位绑定主题 tokens；`class` 仅作样式钩子。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'
import { isRealNodeName } from '@/utils/plugin-code'

export const JUMP_CAN_VIEWBOX = { width: 68.03, height: 8.5 }

/** 无名称时的默认文案（符号库旁注原文，可编辑说明非符号本体） */
export const JUMP_CAN_DEFAULT_LABEL = '至CAN系统原理图'

/** 转接符线宽（源文件 stroke-width="1.08"） */
export const JUMP_CAN_STROKE_WIDTH = '1.08'

export const JUMP_CAN_ELEMENTS: SymbolElement[] = [
  // 源路径 `M758.87,376.3l-.67-2.35s-.65-2.8-3.86-2.98l-26.56-.11-2.28-3.06-2.29,3.04-27.78-.12c-3.2.14-3.89,2.94-3.89,2.94l-.7,2.35`，
  // 起点平移后为 (68.03, 8.5)，其余为相对命令故原样保留。
  {
    tag: 'path',
    attrs: {
      d: 'M68.03 8.5 l-.67 -2.35 s-.65 -2.8 -3.86 -2.98 l-26.56 -.11 -2.28 -3.06 -2.29 3.04 -27.78 -.12 c-3.2 .14 -3.89 2.94 -3.89 2.94 l-.7 2.35',
      fill: 'none',
      stroke: '{{stroke}}',
      'stroke-linecap': 'round',
      'stroke-linejoin': 'round',
      'stroke-width': JUMP_CAN_STROKE_WIDTH,
      class: 'jump-line',
    },
  },
]

export const JUMP_CAN_GEOMETRY: SymbolGeometry = {
  viewBox: JUMP_CAN_VIEWBOX,
  elements: JUMP_CAN_ELEMENTS,
}

/**
 * 转接符说明文字（画布 `JumpCanNode.vue` 与导出 `svg-export.ts` 共用，保证两侧同口径）：
 * 节点名称有效则用名称、否则回退默认文案 {@link JUMP_CAN_DEFAULT_LABEL}——
 * 与搭铁回退 'GND'、继电器回退 '继电器' 同一惯例，符号始终可辨识。
 * 「名称无效」走 {@link isRealNodeName} 统一口径（空 / 就是自动节点 id / 调色板占位 id）。
 */
export function jumpCanLabel(data: Record<string, any> = {}): string {
  const raw = data.name ?? data.label
  return isRealNodeName(raw, data.id) ? String(raw).trim() : JUMP_CAN_DEFAULT_LABEL
}
