/**
 * 搭铁点符号几何 —— 与 `GroundNode.vue` 原硬编码逐条对齐的共享数据化版本。
 *
 * 坐标系 `viewBox 0 0 60 17.3`：三条递减横线（最长在上），线宽 5.6。
 * 色走 `{{stroke}}` 占位，由消费方（画布组件 / SVG 导出）绑定主题 tokens，
 * 与 `data.symbol` 外部重绘覆盖共用同一套变量约定。
 *
 * ⚠️ viewBox 必须**紧贴三条线的绘制范围**（首线 y=0、末线 y=17.3），不能留上下留白：
 * 节点尺寸按《节点高度和宽度》是 4.869×1.517mm，导出/画布都按「铺满节点框」缩放，
 * 一旦 viewBox 比图形高，实际墨迹就只占框高的 62%（量出来 0.94mm），对不上表。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'
import { isRealNodeName } from '@/utils/plugin-code'

export const GROUND_VIEWBOX = { width: 60, height: 17.3 }

/** 三条横线的公共线宽（规范实测 ≈ 线长的 9.4%） */
export const GROUND_STROKE_WIDTH = '5.6'

/** 搭铁编号无效时的兜底显示值（画布与导出共用） */
export const GROUND_FALLBACK_LABEL = 'GND'

/**
 * 搭铁显示编号（画布 `GroundNode.vue` 与导出 `svg-export.ts` 共用，**口径只能有一份**）。
 *
 * <p>名称有效（{@link isRealNodeName}：非空 / 不等于节点 id / 非调色板占位 id）→ 用名称；
 * 否则回落 {@link GROUND_FALLBACK_LABEL}（'GND'）。这样「无名称」「名称是占位 id」两类接地
 * 在画布与导出显示完全一致，不会再出现「画布 GND、导出空白/一截 circuit-…」的分裂。
 */
export function groundDisplayName(data: Record<string, any> = {}): string {
  const raw = data.name ?? data.label
  return isRealNodeName(raw, data.id) ? String(raw).trim() : GROUND_FALLBACK_LABEL
}

function groundLine(x1: number, y: number, x2: number): SymbolElement {
  return {
    tag: 'line',
    attrs: {
      x1: String(x1),
      y1: String(y),
      x2: String(x2),
      y2: String(y),
      stroke: '{{stroke}}',
      'stroke-width': GROUND_STROKE_WIDTH,
    },
  }
}

export const GROUND_ELEMENTS: SymbolElement[] = [
  groundLine(0, 0, 60),
  groundLine(12.2, 8.65, 47.8),
  groundLine(19.6, 17.3, 40.4),
]

export const GROUND_GEOMETRY: SymbolGeometry = { viewBox: GROUND_VIEWBOX, elements: GROUND_ELEMENTS }
