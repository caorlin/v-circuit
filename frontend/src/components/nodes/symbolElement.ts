/**
 * 电路符号的声明式几何：`SymbolGeometry = viewBox + 图元清单`。
 *
 * 画布节点组件（`v-for` + `<component :is>`）、调色板真组件预览与 SVG 导出
 * （`utils/svg-export.ts` 的 `createElementNS`）消费同一份数据，
 * 保证导出图与画布逐像素一致、不再漂移。
 *
 * 几何数值一律照抄《电器符号.ai》官方符号库 `symbols/electrical-symbols.svg`
 * （1 用户单位 = 1pt），符号内的彩色部分用 `currentColor`，由外层 `color`
 * 属性（保险丝色）在渲染时注入。
 *
 * **重绘支持**：项目样式可下发同名结构的 `symbol`（节点 data / 配件目录），
 * 组件与导出经 `resolveGeometry()` 净化后优先渲染它，几何内置值仅作兜底。
 * 外部几何一律走白名单校验（tag/attr/色值/数值），防注入、防脏数据画崩画布。
 */
export type SymbolTag =
  | 'path'
  | 'rect'
  | 'circle'
  | 'ellipse'
  | 'line'
  | 'polyline'
  | 'polygon'
  | 'text'

export interface SymbolElement {
  tag: SymbolTag
  attrs: Record<string, string>
  /** tag 为 text 时的文字内容 */
  text?: string
}

/** 一份完整可渲染的符号几何（与后端 dict_symbol.elements/view_box 同构） */
export interface SymbolGeometry {
  viewBox: { width: number; height: number }
  elements: SymbolElement[]
}

/** 解析绑定后的几何：viewBox 已展开成模板可直接用的字符串 */
export interface ResolvedSymbol {
  viewBox: string
  viewBoxWidth: number
  viewBoxHeight: number
  elements: SymbolElement[]
  /** true = 采用了外部重绘覆盖；false = 内置兜底几何 */
  custom: boolean
}

export const ALLOWED_TAGS = new Set<string>([
  'path',
  'rect',
  'circle',
  'ellipse',
  'line',
  'polyline',
  'polygon',
  'text',
])

/** 属性白名单：只放几何与绘制属性；一切事件属性（on*）、href、style 均不在列 */
export const ALLOWED_ATTRS = new Set<string>([
  'x',
  'y',
  'width',
  'height',
  'rx',
  'ry',
  'cx',
  'cy',
  'r',
  'x1',
  'y1',
  'x2',
  'y2',
  'points',
  'd',
  'dx',
  'dy',
  'fill',
  'stroke',
  'stroke-width',
  'stroke-linecap',
  'stroke-linejoin',
  'stroke-dasharray',
  'stroke-dashoffset',
  'stroke-miterlimit',
  'stroke-opacity',
  'fill-opacity',
  'fill-rule',
  'paint-order',
  'opacity',
  'vector-effect',
  'font-size',
  'font-weight',
  'font-family',
  'text-anchor',
  'dominant-baseline',
  'letter-spacing',
  'transform',
])

const NUMERIC_ATTRS = new Set<string>([
  'x',
  'y',
  'width',
  'height',
  'rx',
  'ry',
  'cx',
  'cy',
  'r',
  'x1',
  'y1',
  'x2',
  'y2',
  'dx',
  'dy',
  'stroke-width',
  'stroke-dashoffset',
  'stroke-miterlimit',
  'stroke-opacity',
  'fill-opacity',
  'opacity',
  'font-size',
  'letter-spacing',
])

const COLOR_ATTRS = new Set<string>(['fill', 'stroke'])

/** 颜色：#hex / none / currentColor / transparent / 严格 rgb(a)() / 常用色名 */
const COLOR_RE = /^(#[0-9a-fA-F]{3,8}|none|currentColor|transparent)$/
const RGB_RE =
  /^rgba?\(\s*\d{1,3}%?\s*,\s*\d{1,3}%?\s*,\s*\d{1,3}%?\s*(?:,\s*(?:\d{1,3}%?|0?\.\d+|1)\s*)?\)$/
const NAMED_COLORS = new Set([
  'black', 'white', 'red', 'green', 'blue', 'yellow', 'orange', 'purple', 'brown',
  'gray', 'grey', 'silver', 'gold', 'pink', 'cyan', 'magenta', 'maroon', 'olive',
  'lime', 'navy', 'teal', 'aqua', 'fuchsia', 'darkgray', 'dimgray', 'lightgray',
  'lightblue', 'lightgreen', 'lightyellow', 'wheat', 'beige', 'ivory', 'coral',
])
export function isColor(value: string): boolean {
  return COLOR_RE.test(value) || RGB_RE.test(value) || NAMED_COLORS.has(value.toLowerCase())
}
/** 数值（可带 px 后缀），允许嵌套 {{var}} 占位 */
const NUMERIC_RE = /^(?:\d+(?:\.\d+)?(?:px)?|\{\{[A-Za-z][A-Za-z0-9]*\}\}(?:px)?)$/
/** 通用安全值：字母数字与几何符号字符（d/points/dasharray/font-family/anchor 等） */
const GENERIC_RE = /^[A-Za-z0-9 ,.%#()-]+$/
/** transform 只收几何变换函数，且整串仅含安全字符 */
const TRANSFORM_RE =
  /^(?:\s*(?:translate|scale|rotate|matrix)\s*\(\s*[-\d.,\s]*\s*\)\s*)+$/
/** 变量占位符 `{{name}}` */
const VAR_RE = /\{\{([A-Za-z][A-Za-z0-9]*)\}\}/g

const MAX_ELEMENTS = 200
const MAX_PATH_CHARS = 8000

function isVarWrapped(value: string): boolean {
  return /^\{\{[A-Za-z][A-Za-z0-9]*\}\}$/.test(value)
}

/** 单属性值校验（净化即拒绝：宁可回落内置几何，也不渲染可疑内容） */
function validAttr(attr: string, value: string): boolean {
  if (value.length > MAX_PATH_CHARS) return false
  if (isVarWrapped(value)) return true
  if (attr === 'transform') return TRANSFORM_RE.test(value)
  if (COLOR_ATTRS.has(attr)) {
    // 色值里可以整体套一个 {{var}}（如 fill="{{fill}}"），混合形态不允许
    if (value.includes('{{')) return isVarWrapped(value)
    return isColor(value)
  }
  if (NUMERIC_ATTRS.has(attr)) {
    // dasharray 等允许「数字+var」混合
    const stripped = value.replace(VAR_RE, '0')
    return NUMERIC_RE.test(stripped) || GENERIC_RE.test(stripped)
  }
  if (attr === 'class') return /^[a-z][a-z0-9_-]{0,40}$/.test(value)
  return GENERIC_RE.test(value)
}

/** 拒绝即回落内置；打出具体原因，否则手工编辑几何失败时无从排查（编辑器实时校验传 silent 免刷屏） */
function reject(reason: string, raw: unknown, silent: boolean): null {
  if (!silent) console.warn(`[symbolGeometry] ${reason}，已回落内置几何`, raw)
  return null
}

/**
 * 解析并净化外部下发的几何；结构/取值任何一处不合法即回落内置（原因见控制台）。
 * 兼容 JSON 字符串（后端 json 列经网关透传可能仍是字符串）与数值型 attrs
 * （手工编辑 / 后端 JSON 里 `x: 2` 与 `x: "2"` 同义）。
 */
export function parseSymbolGeometry(raw: unknown, silent = false): SymbolGeometry | null {
  const fail = (reason: string, ctx: unknown) => reject(reason, ctx, silent)
  let value: any = raw
  if (typeof value === 'string') {
    try {
      value = JSON.parse(value)
    } catch {
      return fail('symbol 不是合法 JSON', raw)
    }
  }
  if (!value || typeof value !== 'object') return fail('symbol 不是对象', raw)
  const vb = value.viewBox ?? value.view_box
  const vw = Number(vb?.width ?? vb?.w)
  const vh = Number(vb?.height ?? vb?.h)
  if (!Number.isFinite(vw) || !Number.isFinite(vh) || vw <= 0 || vh > 4096 || vh <= 0 || vw > 4096) {
    return fail('viewBox 缺失或非法（须 0 < 宽高 ≤ 4096）', value?.viewBox ?? value?.view_box)
  }
  if (!Array.isArray(value.elements) || value.elements.length === 0) {
    return fail('elements 缺失或为空', raw)
  }
  if (value.elements.length > MAX_ELEMENTS) {
    return fail(`elements 超过 ${MAX_ELEMENTS} 条`, raw)
  }

  const elements: SymbolElement[] = []
  for (const [i, el] of value.elements.entries()) {
    if (!el || typeof el !== 'object') return fail(`elements[${i}] 不是对象`, raw)
    if (typeof el.tag !== 'string' || !ALLOWED_TAGS.has(el.tag)) {
      return fail(`elements[${i}].tag「${String(el.tag)}」不在白名单`, raw)
    }
    if (!el.attrs || typeof el.attrs !== 'object') return fail(`elements[${i}].attrs 缺失`, raw)
    const attrs: Record<string, string> = {}
    for (const [attr, v] of Object.entries(el.attrs as Record<string, unknown>)) {
      // 白名单外的键（on*/href/style/未知）直接致命：整份几何不可信，回落内置
      if (!ALLOWED_ATTRS.has(attr) && attr !== 'class') {
        return fail(`elements[${i}].attrs.${attr} 不在白名单`, raw)
      }
      // 数值型 attrs 宽容为字符串（JSON 数字与字符串同义）；其余非字符串仍拒绝
      const s = typeof v === 'string' ? v : typeof v === 'number' && Number.isFinite(v) ? String(v) : null
      if (s == null) return fail(`elements[${i}].attrs.${attr} 不是字符串/数字`, raw)
      if (!validAttr(attr, s)) return fail(`elements[${i}].attrs.${attr}="${s}" 取值非法`, raw)
      attrs[attr] = s
    }
    const text = el.text == null ? undefined : String(el.text)
    if (text && /[<>&]/.test(text)) return fail(`elements[${i}].text 含非法字符`, raw)
    elements.push(text != null ? { tag: el.tag as SymbolTag, attrs, text } : { tag: el.tag as SymbolTag, attrs })
  }
  return { viewBox: { width: vw, height: vh }, elements }
}

/** 把 attrs/text 里的 `{{var}}` 占位替换为具体值（主题 tokens → 几何色） */
function bindVars(value: string, vars: Record<string, string>): string {
  return value.replace(VAR_RE, (whole, name: string) =>
    Object.prototype.hasOwnProperty.call(vars, name) ? vars[name]! : whole,
  )
}

/** 对一份图元清单做主题变量绑定，返回渲染用的最终属性（净化/回落前的编辑器实时预览用） */
function bindElementsVars(
  elements: SymbolElement[],
  vars: Record<string, string>,
): SymbolElement[] {
  return elements.map((el) => {
    const attrs: Record<string, string> = {}
    for (const [k, v] of Object.entries(el.attrs)) attrs[k] = bindVars(v, vars)
    return el.text != null ? { tag: el.tag, attrs, text: bindVars(el.text, vars) } : { tag: el.tag, attrs }
  })
}

/**
 * 重绘编辑器的实时预览：把一份（可能尚未合法的）几何按主题变量展开，
 * 不做净化、不回落内置——编辑器要如实反映用户当前的草稿。
 */
export function renderGeometry(
  geometry: SymbolGeometry,
  vars: Record<string, string> = {},
): ResolvedSymbol {
  return {
    viewBox: `0 0 ${geometry.viewBox.width} ${geometry.viewBox.height}`,
    viewBoxWidth: geometry.viewBox.width,
    viewBoxHeight: geometry.viewBox.height,
    elements: bindElementsVars(geometry.elements, vars),
    custom: true,
  }
}

/**
 * 重绘几何的统一消费口：`raw`（节点 data.symbol / 目录下发）合法则用之，
 * 否则回落 `builtin`；`vars` 用于把几何里的 `{{stroke}}` 等占位绑定到主题 tokens。
 */
export function resolveGeometry(
  raw: unknown,
  builtin: SymbolGeometry,
  vars: Record<string, string> = {},
): ResolvedSymbol {
  const parsed = raw == null ? null : parseSymbolGeometry(raw)
  const source = parsed ?? builtin
  return {
    viewBox: `0 0 ${source.viewBox.width} ${source.viewBox.height}`,
    viewBoxWidth: source.viewBox.width,
    viewBoxHeight: source.viewBox.height,
    elements: bindElementsVars(source.elements, vars),
    custom: parsed != null,
  }
}
