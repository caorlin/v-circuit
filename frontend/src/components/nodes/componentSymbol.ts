/**
 * 模块框符号几何 —— 主/次模块（含电源框变体）与非完整模块的共享数据化版本。
 *
 * 普通模块：坐标系 `viewBox 0 0 140 60`（preserveAspectRatio=none 拉伸），
 * 内框 x∈[1,139]、y∈[1,59]，`vector-effect=non-scaling-stroke` 保证拉伸时
 * 边框仍为 tokens.strokeWidth 的屏幕像素宽。矩形怎么拉都只是矩形，所以可以拉伸。
 *
 * 非完整模块：**不拉伸**，按节点实际尺寸现生成路径（`incompleteGeometry(w, h)`）——
 * 右侧撕裂边的幅度是绝对单位，宽高变化只改直边长度、弧度不变（见 `nodePaths.ts`）。
 *
 * 色全部走 `{{fill}}/{{stroke}}/{{sw}}/{{rx}}` 占位：电源框与普通模块是同一
 * 几何的两个主题变体（消费方按 type 选 tokens 再绑定）。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'
import { incompleteModulePath } from './nodePaths'

export const COMPONENT_VIEWBOX = { width: 140, height: 60 }

/** 非完整模块的标准节点尺寸（高 25mm = 100 单位），用于编辑器预览与 AI 参考几何 */
export const INCOMPLETE_STANDARD_SIZE = { width: 140, height: 100 }

export const COMPONENT_ELEMENTS: SymbolElement[] = [
  {
    tag: 'rect',
    attrs: {
      x: '1',
      y: '1',
      width: '138',
      height: '58',
      rx: '{{rx}}',
      fill: '{{fill}}',
      stroke: '{{stroke}}',
      'stroke-width': '{{sw}}',
      'vector-effect': 'non-scaling-stroke',
      class: 'comp-body',
    },
  },
]

export const COMPONENT_GEOMETRY: SymbolGeometry = {
  viewBox: COMPONENT_VIEWBOX,
  elements: COMPONENT_ELEMENTS,
}

/**
 * 非完整模块几何：viewBox 与节点尺寸 1:1，因此画布上的 SVG 只做整图均匀缩放，
 * 撕裂边的弧度不会被拉伸改写。画布组件与 SVG 导出都调本函数，保证两处一致。
 */
export function incompleteGeometry(w: number, h: number): SymbolGeometry {
  const elements: SymbolElement[] = [
    {
      tag: 'path',
      attrs: {
        d: incompleteModulePath(w, h),
        fill: '{{fill}}',
        stroke: '{{stroke}}',
        'stroke-width': '{{sw}}',
        'vector-effect': 'non-scaling-stroke',
        class: 'node-body',
      },
    },
  ]
  return { viewBox: { width: w, height: h }, elements }
}

/** 标准尺寸下的非完整模块几何（重绘编辑器的内置参照与调色板预览用） */
export const INCOMPLETE_GEOMETRY: SymbolGeometry = incompleteGeometry(
  INCOMPLETE_STANDARD_SIZE.width,
  INCOMPLETE_STANDARD_SIZE.height,
)
