/**
 * 双绞线符号几何 —— 与 `TwistedPairNode.vue` / `svg-export.ts` 原硬编码逐条对齐。
 *
 * 坐标系 `viewBox 0 0 76.2 10.8`（xMidYMid meet）：两条交叉斜线 + 两端半圆
 * （半径 = 高度的一半）。色走 `{{stroke}}` 占位绑定主题 tokens；
 * `class="twist-line"` 仅作样式钩子（悬停反馈走组件整图 brightness，不再依赖它）。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'

export const TWISTED_VIEWBOX = { width: 76.2, height: 10.8 }

/** 绞线线宽（符号表该 path 未设 stroke-width，即默认 1pt） */
export const TWISTED_STROKE_WIDTH = '1'

export const TWISTED_PATHS = [
  'M 5.4 0 L 70.8 10.8',
  'M 5.4 10.8 L 70.8 0',
  'M 5.4 0 A 5.4 5.4 0 0 0 5.4 10.8',
  'M 70.8 0 A 5.4 5.4 0 0 1 70.8 10.8',
]

export const TWISTED_ELEMENTS: SymbolElement[] = TWISTED_PATHS.map((d) => ({
  tag: 'path' as const,
  attrs: {
    d,
    fill: 'none',
    stroke: '{{stroke}}',
    'stroke-width': TWISTED_STROKE_WIDTH,
    class: 'twist-line',
  },
}))

export const TWISTED_GEOMETRY: SymbolGeometry = {
  viewBox: TWISTED_VIEWBOX,
  elements: TWISTED_ELEMENTS,
}
