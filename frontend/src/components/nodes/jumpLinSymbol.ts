/**
 * 「至LIN系统原理图」转接符几何 —— 逐条照抄官方符号库 `symbols/electrical-symbols.svg`
 * 的转接符路径（提取自《电器符号.ai》岚图电路图开发标准）。
 *
 * 坐标系：取平移后的实际包围盒 `viewBox 0 0 15.52 8.7`（1 单位 = 1pt）。
 * 源路径位于用户坐标 x∈[785.06, 800.58]、y∈[343.71, 352.41]，
 * 故整体平移 `(-785.06, -343.71)`，path 只平移不改形状（不做手工重画）。
 *
 * 观感：一条短波浪线（转接符）。与 CAN 转接符的区别：源路径**未设 stroke-width**
 * （= 默认 1pt），且未设 linecap/linejoin。色走 `{{stroke}}` 占位绑定主题 tokens。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'
import { isRealNodeName } from '@/utils/plugin-code'

export const JUMP_LIN_VIEWBOX = { width: 15.52, height: 8.7 }

/** 无名称时的默认文案（符号库旁注原文，可编辑说明非符号本体） */
export const JUMP_LIN_DEFAULT_LABEL = '至LIN系统原理图'

/** 转接符线宽（源文件未设 stroke-width，即默认 1pt） */
export const JUMP_LIN_STROKE_WIDTH = '1'

export const JUMP_LIN_ELEMENTS: SymbolElement[] = [
  // 源路径 `M800.58,348.06s-3.79-4.35-8.15,0c-4.35,4.35-7.37,0-7.37,0`，
  // 起点平移后为 (15.52, 4.35)，其余为相对命令故原样保留。
  {
    tag: 'path',
    attrs: {
      d: 'M15.52 4.35 s-3.79 -4.35 -8.15 0 c-4.35 4.35 -7.37 0 -7.37 0',
      fill: 'none',
      stroke: '{{stroke}}',
      'stroke-miterlimit': '10',
      'stroke-width': JUMP_LIN_STROKE_WIDTH,
      class: 'jump-line',
    },
  },
]

export const JUMP_LIN_GEOMETRY: SymbolGeometry = {
  viewBox: JUMP_LIN_VIEWBOX,
  elements: JUMP_LIN_ELEMENTS,
}

/**
 * 转接符说明文字（画布 `JumpLinNode.vue` 与导出 `svg-export.ts` 共用，保证两侧同口径）：
 * 节点名称有效则用名称、否则回退默认文案 {@link JUMP_LIN_DEFAULT_LABEL}——
 * 与搭铁回退 'GND'、继电器回退 '继电器' 同一惯例，符号始终可辨识。
 * 「名称无效」走 {@link isRealNodeName} 统一口径（空 / 就是自动节点 id / 调色板占位 id）。
 */
export function jumpLinLabel(data: Record<string, any> = {}): string {
  const raw = data.name ?? data.label
  return isRealNodeName(raw, data.id) ? String(raw).trim() : JUMP_LIN_DEFAULT_LABEL
}
