/**
 * 对接插件符号几何 —— 逐条照抄《电器符号.ai》导出的 `对插件.svg`
 * （A4 pt 画布，1 用户单位 = 1pt），与 `fuseSymbol.ts` / `relaySymbol.ts` 同一口径。
 *
 * 坐标系 `viewBox 0 0 7.88 19.78`（= 文件里的白色底框），节点默认尺寸 11.12×27.912
 * （2.78×6.978mm × 4 单位/mm，《节点高度和宽度》文件；渲染时按 `xMidYMid meet` 等比缩放）。
 * 自上而下：顶部引线 → 扁拱形 → 中央黑芯 → 底部引线。
 * 外壳为**白色不透明底**（2026-10-16 按用户要求改成与元件插头 `elementPlugSymbol.ts`
 * 一致的口径；改前是透明 `fill:'none'`）。
 * 色走 `{{stroke}}` 占位绑定主题 tokens；`class` 仅作样式钩子（悬停反馈走组件整图 brightness，不再依赖它）。
 *
 * ⚠️ **已知取舍**：白底会遮住穿过插件的导线，与《电器符号》「不遮挡穿过插件的导线」
 * 这条规范冲突（改前的透明外壳正是为此）。本次按用户明确要求改白底；
 * 若要回归透明，把下面外壳 rect 的 `fill` 改回 `'none'` 即可，其余不动。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'

export const TERMINAL_VIEWBOX = { width: 7.88, height: 19.78 }

/** 引线与拱形的规范线宽（文件：引线 0.8pt） */
export const TERMINAL_STROKE_WIDTH = '0.8'

/** 拱形的规范线宽（文件：拱与黑芯包边 0.85pt） */
export const TERMINAL_ARCH_STROKE_WIDTH = '0.85'

function plugLine(attrs: Record<string, string>): SymbolElement {
  return {
    tag: 'line',
    attrs: {
      ...attrs,
      fill: 'none',
      stroke: '{{stroke}}',
      'stroke-width': TERMINAL_STROKE_WIDTH,
      'stroke-linecap': 'butt',
      class: 'plug-line',
    },
  }
}

export const TERMINAL_ELEMENTS: SymbolElement[] = [
  // 外壳：白色不透明底 + 无描边，仅作为内部图元的定位范围（范围取文件的白色底框）。
  // 2026-10-16：`fill` 由 `'none'` 改为 `'#ffffff'`，与元件插头（elementPlugSymbol.ts）的
  // 外壳底色统一。⚠️ 副作用见文件头「已知取舍」：会遮住穿过插件的导线。
  // 不用 `transparent` 的历史理由（WPS/Illustrator/PDF 转换器不认该关键字、会回落成黑色）
  // 在本分支不适用，但保留 `'#ffffff'` 这种任何解析器都认的显式色值，语义也更明确。
  {
    tag: 'rect',
    attrs: { x: '0', y: '0', width: '7.88', height: '19.78', fill: '#ffffff', stroke: 'none' },
  },
  plugLine({ x1: '3.94', y1: '0.75', x2: '3.94', y2: '5.18' }),
  // 拱形：扁半椭圆（横半轴 3.49、纵半轴 2.49），A 弧 + sweep 1 → 拱顶朝上
  {
    tag: 'path',
    attrs: {
      d: 'M 0.45 8.02 A 3.49 2.49 0 0 1 7.43 8.02',
      fill: 'none',
      stroke: '{{stroke}}',
      'stroke-width': TERMINAL_ARCH_STROKE_WIDTH,
      'stroke-linecap': 'butt',
      class: 'plug-line',
    },
  },
  // 中央黑芯：文件为 1.15×5.4 的矩形（0.85 描边居中）→ 等效外框 2×6.25，按实心矩形画
  {
    tag: 'rect',
    attrs: {
      x: '2.94',
      y: '7.82',
      width: '2',
      height: '6.25',
      fill: '{{stroke}}',
      stroke: 'none',
      class: 'plug-core',
    },
  },
  plugLine({ x1: '3.94', y1: '14.67', x2: '3.94', y2: '19.1' }),
]

export const TERMINAL_GEOMETRY: SymbolGeometry = {
  viewBox: TERMINAL_VIEWBOX,
  elements: TERMINAL_ELEMENTS,
}
