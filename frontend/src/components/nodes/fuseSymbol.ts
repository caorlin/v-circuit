/**
 * 保险丝符号几何与配色 —— 逐条照抄官方符号库 `symbols/electrical-symbols.svg`
 * 的 `sym-fuse`（提取自《电器符号.ai》岚图电路图开发标准）。
 *
 * 坐标系 `viewBox 0 0 14.17 22.68`（1 单位 = 1pt），节点默认尺寸 20×32
 * 与符号宽高比（0.625）一致，等比缩放。
 *
 * 画布组件 `FuseNode.vue` 与 SVG 导出 `utils/svg-export.ts` 共用同一份
 * `FUSE_ELEMENTS`，避免两处绘制漂移。彩色图元用 `currentColor`，
 * 渲染侧在外层 `color` 注入熔丝色（25A 的浅琥珀对应「透明外壳」的画法）。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'
import { isRealNodeName } from '@/utils/plugin-code'

/** 符号坐标系尺寸（导出时按节点实际尺寸等比映射） */
export const FUSE_VIEWBOX = { width: 14.17, height: 22.68 }

/** 外壳描边（规范 0.5pt，符号表权威值 #231815） */
export const FUSE_SHELL_STROKE = '#231815'

/** 熔丝带与端点圆包的黑色包边（规范 0.5pt，#040000） */
export const FUSE_INK_STROKE = '#040000'

/** sym-fuse 全量图元，绘制顺序与官方符号库一致 */
export const FUSE_ELEMENTS: SymbolElement[] = [
  // 外壳：白底 + 0.5pt 黑框
  {
    tag: 'rect',
    attrs: {
      x: '0',
      y: '0',
      width: '14.17',
      height: '22.68',
      fill: '#ffffff',
      stroke: FUSE_SHELL_STROKE,
      'stroke-width': '0.5',
    },
  },
  // 熔丝体 S 形带（熔丝色）
  {
    tag: 'path',
    attrs: {
      d: 'M5.36 5.34 L4.88 6.07 C4.88 6.07 4.35 7.06 4.35 7.75 C4.35 8.43 4.36 9.5 4.68 10.15 C5 10.8 6.08 12.12 6.56 12.55 C7.04 12.99 8.18 13.91 8.37 14.9 C8.57 15.89 8.64 16.29 8.62 16.77 C8.62 16.77 9.06 17.01 9.25 16.61 C9.43 16.21 10.13 14.13 9.78 13.19 C9.43 12.25 9.13 11.33 8.76 10.95 C8.38 10.58 7.79 10.1 7.45 9.93 C7.11 9.76 7.03 9.5 6.9 9.37 C6.78 9.25 6.57 8.86 6.45 8.75 C6.33 8.63 6.34 8.18 6.12 7.96 C5.9 7.75 5.73 6.17 5.73 5.95 C5.73 5.73 5.89 5.46 5.89 5.46 L5.75 5.18 L5.36 5.34',
      fill: 'currentColor',
      stroke: 'none',
    },
  },
  // 上下端点圆片（熔丝色）
  { tag: 'circle', attrs: { cx: '7.08', cy: '3.36', r: '2.04', fill: 'currentColor', stroke: 'none' } },
  { tag: 'circle', attrs: { cx: '7.08', cy: '19.18', r: '2.04', fill: 'currentColor', stroke: 'none' } },
  // 包边：圆片与熔丝带的 0.5pt 黑色轮廓
  {
    tag: 'path',
    attrs: {
      d: 'M7.14 17.04 C5.9 17.04 4.9 18.04 4.9 19.22 C4.9 20.46 5.9 21.46 7.14 21.46 C8.38 21.46 9.39 20.46 9.39 19.22 C9.39 18.04 8.38 17.04 7.14 17.04 M7.14 1.21 C5.9 1.21 4.9 2.22 4.9 3.34 C4.9 4.58 5.9 5.52 7.14 5.52 C8.38 5.52 9.39 4.58 9.39 3.34 C9.39 2.22 8.38 1.21 7.14 1.21 M5.67 4.99 C5.61 7.53 5.84 8.18 6.96 9.3 C8.2 10.54 9.33 10.96 9.74 12.96 C10.09 14.56 9.62 16.45 8.62 17.51 M8.56 17.57 C8.74 16.74 8.56 14.68 7.91 13.91 C6.96 12.67 5.25 11.84 4.6 9.95 C3.66 7.18 5.31 5.35 5.67 4.99',
      fill: 'none',
      stroke: FUSE_INK_STROKE,
      'stroke-width': '0.5',
    },
  },
]

/**
 * 各额定电流保险丝的熔丝颜色。
 * 取值为官方符号库 `fuse-strip` 预览的登记色（非通用色码表）。
 */
export const FUSE_SPEC: Record<string, { color: string }> = {
  fuse_25a: { color: '#ecbe77' },
  fuse_5a: { color: '#c54f1d' },
  fuse_7_5a: { color: '#62431e' },
  fuse_20a: { color: '#efea3a' },
  fuse_30a: { color: '#2a893b' },
  fuse_15a: { color: '#1c489d' },
  fuse_10a: { color: '#e6221d' },
  fuse_40a: { color: '#dd4212' },
  // 其他大容量保险丝：白底（白填充 + 黑包边，呈现空心观感）
  fuse_large: { color: '#ffffff' },
}

/** 全部保险丝形状（含大容量），供导出侧判断走哪套绘制 */
export const FUSE_SHAPES = new Set(Object.keys(FUSE_SPEC))

/**
 * 各档保险丝的容量标签（与 `FUSE_SPEC` 同键）。
 * 这是「按 shape 推导容量」的唯一来源：`register.ts` 的注册尺寸表与
 * 画布 `FuseNode.vue` / 导出 `svg-export.ts` 的编号容量标注都取这里，避免两处各写一份。
 */
export const FUSE_RATING_LABELS: Record<string, string> = {
  fuse_5a: '5A',
  fuse_7_5a: '7.5A',
  fuse_10a: '10A',
  fuse_15a: '15A',
  fuse_20a: '20A',
  fuse_25a: '25A',
  fuse_30a: '30A',
  fuse_40a: '40A',
  fuse_large: '大容量',
}

/** 编号容量标注的字号（画布 HTML 文本与导出 SVG 文本共用，保证两侧同字号） */
export const FUSE_LABEL_FONT_SIZE = 8

/** sym-fuse 的完整几何（重绘链路的内置兜底；消费口见 symbolElement.resolveGeometry） */
export const FUSE_GEOMETRY: SymbolGeometry = { viewBox: FUSE_VIEWBOX, elements: FUSE_ELEMENTS }

/** 熔丝颜色：登记色优先，其次节点数据覆盖，最后按「其他大容量」的白色处理 */
export function fuseColorOf(shape: string, data: Record<string, any> = {}): string {
  const fromShape = FUSE_SPEC[shape]
  if (fromShape) return fromShape.color
  const custom = data.fuseColor ?? data.fuseStroke
  return custom ? String(custom) : FUSE_SPEC.fuse_large!.color
}

/**
 * 保险丝编号（标注第一行）：节点名称优先，回退 label。
 *
 * <p>判为「无编号」的三种情况（都返回空串，消费方不画任何编号容量文字）：
 * <ol>
 *   <li>名称为空；</li>
 *   <li>名称恰等于节点 id（加载链路 `addX6Node` 在缺少名称时会把 id 兜底写进 `data.name`）——
 *       由 {@link isRealNodeName} 统一判定，同时也覆盖调色板占位 id；</li>
 *   <li>名称等于该 shape 的**额定电流标签**（`FUSE_RATING_LABELS[shape]`）：调色板新增保险丝时
 *       `placePaletteNode` 把 `data.name/label` 写成调色板 label，而保险丝 label 就是额定电流
 *       （如 `'10A'`）—— 那是**容量**不是编号，不能当编号画出来（否则出现「10A / 10A」重复）。</li>
 * </ol>
 * 需要 shape 才能比对额定电流，故调用方（`FuseNode.vue` / `svg-export.ts`）都要传入 shape。
 */
export function fuseCodeOf(data: Record<string, any> = {}, shape = ''): string {
  const raw = data.name ?? data.label
  if (!isRealNodeName(raw, data.id)) return ''
  const code = String(raw).trim()
  const rating = FUSE_RATING_LABELS[shape] ?? ''
  if (rating && code === rating) return ''
  return code
}

/**
 * 保险丝容量（标注第二行）：依次尝试 `data.rating` → `data.pinNumber` → `data.current`，
 * 都没有时按 shape 从 `FUSE_RATING_LABELS` 推导；仍无则返回空串（消费方不画这一行）。
 */
export function fuseRatingOf(data: Record<string, any> = {}, shape = ''): string {
  const raw = data.rating ?? data.pinNumber ?? data.current
  const direct = raw == null ? '' : String(raw).trim()
  if (direct) return direct
  return FUSE_RATING_LABELS[shape] ?? ''
}

/**
 * 保险丝右侧标注的**最终行**（0 / 1 / 2 行）：编号在上、容量在下。
 * <ul>
 *   <li>无编号 → 返回空数组（不画任何文字，也不假造名字）；</li>
 *   <li>编号与容量相同（去空白后比较）→ 只画一行，避免「10A / 10A」这类重复。</li>
 * </ul>
 * 画布 `FuseNode.vue` 与导出 `svg-export.ts`（含右侧溢出量估算）都消费它，保证两侧同口径。
 */
export function fuseNumberLines(data: Record<string, any> = {}, shape = ''): string[] {
  const code = fuseCodeOf(data, shape)
  if (!code) return []
  const rating = fuseRatingOf(data, shape)
  const normalize = (s: string) => s.replace(/\s+/g, '')
  if (!rating || normalize(rating) === normalize(code)) return [code]
  return [code, rating]
}
