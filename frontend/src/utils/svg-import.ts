import {
  ALLOWED_ATTRS,
  ALLOWED_TAGS,
  isColor,
  parseSymbolGeometry,
  type SymbolElement,
  type SymbolGeometry,
} from '@/components/nodes/symbolElement'

/**
 * SVG → `SymbolGeometry` 直转。
 *
 * 用途：标准配置页上传 SVG 时，本地把矢量原样转成几何（精确坐标 + 实测色），
 * 不必先栅格化再交给 AI 猜——AI 只留给位图/PDF 或直转失败的结构。
 *
 * 与 `parseSymbolGeometry` 同源：tag/attr 白名单直接从 `symbolElement` 取，产出前
 * 再走一遍该校验器兜底，因此"直转"和"AI 产出"过的是同一道闸门。
 * 转换中被迫丢弃/改写的结构全部计入 `report`，由调用方展示给用户（不静默）。
 *
 * Illustrator 导出有两档「样式属性」，都能直转：
 * - 演示属性（Presentation Attributes）：`fill`/`stroke`/`stroke-width` 直接写元素上；
 * - 样式属性（CSS）：元素只挂 `class="stN"`，颜色/线宽/字号全在 `<defs><style>` 的
 *   `.stN{}` 规则里（实测一份 AI 29.0.0 导出的整页电路图：647 个元素带 class、
 *   0 个带内联描边填充）。这类样式表先建成类规则索引，读元素时展开成内联属性，
 *   否则整张图会掉成默认黑填充。
 */

export interface SvgImportReport {
  geometry: SymbolGeometry
  /** 被跳过的结构（`defs`/`image`/渐变…）与数量 */
  skipped: Array<{ name: string; count: number }>
  /** 丢弃的属性个数（class / id / data-* / xmlns…） */
  droppedAttrs: number
  /** 展开的分组（`g` / `a`）：几何被并入子元素 */
  flattenedGroups: number
  /** 内联展开的 `<use>` 引用数 */
  inlinedUses: number
  /** 从 `style="…"` 拆成属性的条数 */
  styleProps: number
  /** `<style>` 里解析出的类规则数（Illustrator「样式属性 = CSS」导出） */
  cssRules: number
  /** 类规则展开到元素上的属性条数 */
  cssProps: number
  /** 带单位（px/pt/mm…）被换算成数值的条数 */
  unitConversions: number
  /** 被净化改写的值（去引号、去百分号、压缩换行等） */
  normalizedValues: number
  /** 拍平的 `<tspan>` 个数 */
  flattenedSpans: number
}

/** CSS 绝对单位 → px（1px = 1/96in）；viewBox 里的用户单位不换算 */
const UNIT_TO_PX: Record<string, number> = {
  px: 1,
  pt: 96 / 72,
  pc: 16,
  mm: 96 / 25.4,
  cm: 96 / 2.54,
  in: 96,
  q: 96 / 101.6,
}

const LENGTH_ATTRS = new Set([
  'x', 'y', 'width', 'height', 'rx', 'ry', 'cx', 'cy', 'r', 'x1', 'y1', 'x2', 'y2',
  'dx', 'dy', 'stroke-width', 'stroke-dashoffset', 'font-size', 'letter-spacing',
])
const COLOR_ATTRS = new Set(['fill', 'stroke'])
/** 可在 `<g>` 上继承给子元素的呈现类属性 */
const INHERITABLE_ATTRS = new Set([
  'fill', 'stroke', 'stroke-width', 'stroke-linecap', 'stroke-linejoin', 'stroke-dasharray',
  'stroke-opacity', 'fill-opacity', 'fill-rule', 'opacity', 'paint-order',
  'font-size', 'font-family', 'font-weight', 'text-anchor', 'dominant-baseline', 'letter-spacing',
  'vector-effect',
])
/** 整棵跳过：承载的是"被引用的定义/特效"，不是直接可见几何 */
const SKIP_TAGS = new Set([
  'defs', 'symbol', 'clippath', 'mask', 'filter', 'marker', 'pattern', 'lineargradient',
  'radialgradient', 'image', 'foreignobject', 'style', 'script', 'title', 'desc', 'metadata',
  'animate', 'animatetransform', 'animatemotion', 'set',
])

const MAX_ELEMENTS = 200
const MAX_USE_DEPTH = 3

/** 一条类规则：`order` 是在样式表里的先后（同权重后者覆盖前者），`body` 是声明原文 */
interface CssRule {
  order: number
  body: string
}

interface Ctx {
  byId: Map<string, Element>
  /** class 名 → 该类的规则清单（按 `order` 升序应用）；空 = 这份 SVG 没用样式表 */
  byClass: Map<string, CssRule[]>
  skipped: Map<string, number>
  droppedAttrs: number
  flattenedGroups: number
  inlinedUses: number
  styleProps: number
  cssProps: number
  unitConversions: number
  normalizedValues: number
  flattenedSpans: number
  /** 无法脱离视口解析的百分比长度（命中时整条图元不可用） */
  percentLengths: number
}

function countSkipped(ctx: Ctx, name: string) {
  ctx.skipped.set(name, (ctx.skipped.get(name) ?? 0) + 1)
}

/** CSS 颜色归一：色名/其它写法统一成 #rrggbb，白名单外的写法交给画布解析 */
function normalizeColor(value: string): string {
  const raw = value.trim()
  if (!raw) return raw
  if (isColor(raw)) return raw
  const probe = document.createElement('canvas').getContext('2d')
  if (!probe) return raw
  probe.fillStyle = '#000000'
  probe.fillStyle = raw
  return typeof probe.fillStyle === 'string' && probe.fillStyle.startsWith('#')
    ? probe.fillStyle
    : raw
}

/** 长度归一：带绝对单位就换算成数值；百分比无法脱离视口解析，返回 null 由调用方处理 */
function normalizeLength(value: string, ctx: Ctx): string | null {
  const raw = value.trim()
  if (!raw) return null
  if (raw.endsWith('%')) {
    ctx.percentLengths++
    return null
  }
  const match = /^(-?[\d.]+)([a-z]*)$/i.exec(raw)
  if (!match) return raw
  const factor = UNIT_TO_PX[match[2]!.toLowerCase()]
  if (factor == null) return raw
  if (match[2]) {
    ctx.unitConversions++
    return String(Number((Number(match[1]) * factor).toFixed(4)))
  }
  return raw
}

/** 几何串（d / points / dasharray）：压缩换行与多余空白——白名单不允许换行字符 */
function normalizeGeometryValue(value: string, ctx: Ctx): string {
  const collapsed = value.replace(/\s+/g, ' ').trim()
  if (collapsed !== value) ctx.normalizedValues++
  return collapsed
}

/** 字体族：白名单不允许引号，去掉引号并压缩空白 */
function normalizeFontFamily(value: string, ctx: Ctx): string {
  const cleaned = value.replace(/["']/g, '').replace(/\s+/g, ' ').trim()
  if (cleaned !== value) ctx.normalizedValues++
  return cleaned
}

/** 单个属性值归一；返回 null 表示丢弃该属性 */
function normalizeValue(name: string, value: string, ctx: Ctx): string | null {
  if (COLOR_ATTRS.has(name)) return normalizeColor(value)
  if (LENGTH_ATTRS.has(name)) return normalizeLength(value, ctx)
  if (name === 'd' || name === 'points' || name === 'stroke-dasharray') {
    return normalizeGeometryValue(value, ctx)
  }
  if (name === 'font-family') return normalizeFontFamily(value, ctx)
  if (name === 'transform') return normalizeGeometryValue(value, ctx)
  return value.trim()
}

/**
 * `fill:#fff;stroke-width:1` 这类声明串 → 白名单属性（值同样要归一）。
 * `fromCss` 只决定计入哪个计数器：内联 `style` 与 `<style>` 类规则展开的属性是两条来源。
 */
function applyDeclarations(style: string, into: Record<string, string>, ctx: Ctx, fromCss: boolean) {
  for (const part of style.split(';')) {
    const [rawName, ...rest] = part.split(':')
    const name = (rawName ?? '').trim().toLowerCase()
    const rawValue = rest.join(':').trim()
    if (!name || !rawValue || !ALLOWED_ATTRS.has(name)) continue
    const value = normalizeValue(name, rawValue, ctx)
    if (value == null || value === '') continue
    into[name] = value
    if (fromCss) ctx.cssProps++
    else ctx.styleProps++
  }
}

/**
 * 样式表 → class 名 → 规则清单。
 *
 * 只收单类选择器（Illustrator 产物全是 `.stN{}`，类名可能是 `._x00E9__x00BB__x0091_…`
 * 这种带转义占位甚至 CJK 的串，所以按"点号开头 + 不含结构字符"判定而不是套 CSS 标识符正则）；
 * 元素/ID/属性/组合器/伪类选择器与 `@media` 一律忽略。声明按块序编号，
 * 同一元素命中多条规则时按编号升序覆盖 —— 与 CSS 同权重按源码顺序生效一致。
 */
function indexStyleRules(styles: string[]): Map<string, CssRule[]> {
  const byClass = new Map<string, CssRule[]>()
  let order = 0
  for (const text of styles) {
    const css = text.replace(/\/\*[\s\S]*?\*\//g, '')
    for (const match of css.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
      const decls = (match[2] ?? '').trim()
      if (!decls) continue
      for (const raw of (match[1] ?? '').split(',')) {
        const sel = raw.trim()
        if (!sel.startsWith('.') || /[ ,>+~*|(){}#:\[\]]/.test(sel.slice(1))) continue
        const cls = sel.slice(1)
        const rules = byClass.get(cls) ?? []
        rules.push({ order: order, body: decls })
        byClass.set(cls, rules)
      }
      order++
    }
  }
  return byClass
}

/** class 值 → 类规则声明；没有对应规则的 class 记入丢弃数（不静默） */
function applyClassDecls(classValue: string, into: Record<string, string>, ctx: Ctx) {
  const matched: CssRule[] = []
  for (const token of classValue.split(/\s+/)) {
    if (!token) continue
    const rules = ctx.byClass.get(token)
    if (rules?.length) matched.push(...rules)
    else ctx.droppedAttrs++
  }
  if (!matched.length) return
  matched.sort((a, b) => a.order - b.order)
  for (const rule of matched) applyDeclarations(rule.body, into, ctx, true)
}

function mergeTransform(parent?: string, own?: string): string | undefined {
  const parts = [parent, own].filter((item): item is string => !!item && !!item.trim())
  return parts.length ? parts.join(' ') : undefined
}

/** 读元素的属性：白名单过滤 + 样式内联 + 值归一；transform 与"百分比尺寸"单独返回 */
function readAttrs(
  el: Element,
  ctx: Ctx,
): { attrs: Record<string, string>; transform?: string; percentLength: boolean } {
  const attrs: Record<string, string> = {}
  const fromClass: Record<string, string> = {}
  const fromStyle: Record<string, string> = {}
  let transform: string | undefined
  const percentBefore = ctx.percentLengths
  for (const attr of Array.from(el.attributes)) {
    const name = attr.name.toLowerCase()
    if (name === 'transform') {
      transform = normalizeGeometryValue(attr.value, ctx)
      continue
    }
    if (name === 'style') {
      applyDeclarations(attr.value, fromStyle, ctx, false)
      continue
    }
    if (name === 'class') {
      // 画布只认 comp-body / node-body 两个值，其余一律靠类规则展开成属性，不保留 class
      applyClassDecls(attr.value, fromClass, ctx)
      continue
    }
    if (!ALLOWED_ATTRS.has(name)) {
      ctx.droppedAttrs++
      continue
    }
    const value = normalizeValue(name, attr.value, ctx)
    if (value != null && value !== '') attrs[name] = value
  }
  // 层叠优先级：演示属性 < <style> 类规则 < 内联 style（属性遍历顺序不可靠，故分桶后合并）
  Object.assign(attrs, fromClass, fromStyle)
  if (attrs.transform) {
    transform = attrs.transform
    delete attrs.transform
  }
  return { attrs, transform, percentLength: ctx.percentLengths > percentBefore }
}

function textOf(el: Element, ctx: Ctx): string {
  if (el.querySelector('tspan')) ctx.flattenedSpans += el.querySelectorAll('tspan').length
  return (el.textContent ?? '').replace(/\s+/g, ' ').trim()
}

/** 递归转换；inherited 为可继承的呈现属性，transform 为已合并的祖先变换 */
function convertElement(el: Element, inherited: Record<string, string>, transform: string | undefined,
                        out: SymbolElement[], ctx: Ctx, useDepth: number) {
  const tag = (el.localName || el.nodeName).toLowerCase()
  if (SKIP_TAGS.has(tag)) {
    countSkipped(ctx, tag)
    return
  }
  const { attrs: own, transform: ownTransform, percentLength } = readAttrs(el, ctx)
  const merged = mergeTransform(transform, ownTransform)
  const withTransform = (attrs: Record<string, string>) =>
    merged ? { ...attrs, transform: merged } : attrs

  // switch 的语义是"取第一个支持的分支"，而各设计工具把真矢量放在其中一个分支里
  // （另一分支常是 foreignObject 栅格回退，已在 SKIP_TAGS 里），按分组全展开最稳
  if (tag === 'g' || tag === 'a' || tag === 'svg' || tag === 'switch') {
    if (tag !== 'svg') ctx.flattenedGroups++
    const nextInherited: Record<string, string> = { ...inherited }
    for (const key of Object.keys(own)) {
      if (INHERITABLE_ATTRS.has(key)) nextInherited[key] = own[key]!
    }
    for (const child of Array.from(el.children)) convertElement(child, nextInherited, merged, out, ctx, useDepth)
    return
  }

  if (tag === 'use') {
    const ref = el.getAttribute('href') ?? el.getAttribute('xlink:href') ?? ''
    const target = ref.startsWith('#') ? ctx.byId.get(ref.slice(1)) : undefined
    if (!target || useDepth >= MAX_USE_DEPTH) {
      countSkipped(ctx, 'use(未解析)')
      return
    }
    const x = Number(el.getAttribute('x') ?? 0) || 0
    const y = Number(el.getAttribute('y') ?? 0) || 0
    const offset = x || y ? `translate(${x} ${y})` : undefined
    ctx.inlinedUses++
    const nextInherited = { ...inherited }
    for (const key of Object.keys(own)) {
      if (INHERITABLE_ATTRS.has(key)) nextInherited[key] = own[key]!
    }
    convertElement(target, nextInherited, mergeTransform(merged, offset), out, ctx, useDepth + 1)
    return
  }

  if (!ALLOWED_TAGS.has(tag)) {
    countSkipped(ctx, tag)
    return
  }

  // 百分比尺寸脱离视口算不出来：整条图元跳过（宁可不画，也不画成 0 宽的空图元）
  if (percentLength) {
    countSkipped(ctx, '元素(百分比尺寸)')
    return
  }

  const attrs: Record<string, string> = { ...inherited, ...own }
  if (tag === 'text') {
    const text = textOf(el, ctx)
    if (!text) {
      countSkipped(ctx, 'text(空)')
      return
    }
    out.push({ tag: 'text', attrs: withTransform(attrs), text })
    return
  }
  out.push({ tag: tag as SymbolElement['tag'], attrs: withTransform(attrs) })
}

/** 建立 id → 元素索引（XML 文档的 getElementById 不可靠），顺带收集样式表原文 */
function indexDoc(doc: Document): { byId: Map<string, Element>; styles: string[] } {
  const byId = new Map<string, Element>()
  const styles: string[] = []
  for (const el of Array.from(doc.querySelectorAll('*'))) {
    const id = el.getAttribute('id')
    if (id && !byId.has(id)) byId.set(id, el)
    if ((el.localName || el.nodeName).toLowerCase() === 'style') {
      const text = el.textContent
      if (text) styles.push(text)
    }
  }
  return { byId, styles }
}

function resolveViewBox(svg: Element, ctx: Ctx): { width: number; height: number } {
  const box = svg.getAttribute('viewBox')
  if (box) {
    const parts = box.trim().split(/[\s,]+/).map(Number)
    const width = parts[2]
    const height = parts[3]
    if (width && height && Number.isFinite(width) && Number.isFinite(height)) {
      return { width: Number(width.toFixed(4)), height: Number(height.toFixed(4)) }
    }
  }
  const width = normalizeLength(svg.getAttribute('width') ?? '', ctx)
  const height = normalizeLength(svg.getAttribute('height') ?? '', ctx)
  const w = Number(width)
  const h = Number(height)
  if (Number.isFinite(w) && w > 0 && Number.isFinite(h) && h > 0) return { width: w, height: h }
  throw new Error('这份 SVG 既没有 viewBox 也没有有效的 width/height，定不出坐标范围')
}

/**
 * 把 SVG 源码转成 `SymbolGeometry`。
 * @param source SVG 文本（`file.text()` 的结果）
 * @throws 结构不可解析、或产出未通过几何白名单校验时抛错（错误信息可直接展示给用户）
 */
export function importSvgGeometry(source: string): SvgImportReport {
  const doc = new DOMParser().parseFromString(source, 'image/svg+xml')
  const parseError = doc.querySelector('parsererror')
  if (parseError) throw new Error('SVG 文件解析失败，可能不是标准 SVG 或文件已损坏')
  const svg = doc.documentElement
  if (!svg || svg.localName.toLowerCase() !== 'svg') throw new Error('顶层元素不是 <svg>')

  const { byId, styles } = indexDoc(doc)
  const byClass = indexStyleRules(styles)
  const ctx: Ctx = {
    byId,
    byClass,
    skipped: new Map(),
    droppedAttrs: 0,
    flattenedGroups: 0,
    inlinedUses: 0,
    styleProps: 0,
    cssProps: 0,
    unitConversions: 0,
    normalizedValues: 0,
    flattenedSpans: 0,
    percentLengths: 0,
  }
  const viewBox = resolveViewBox(svg, ctx)
  const rootAttrs = readAttrs(svg, ctx)
  const rootInherited: Record<string, string> = {}
  for (const key of Object.keys(rootAttrs.attrs)) {
    if (INHERITABLE_ATTRS.has(key)) rootInherited[key] = rootAttrs.attrs[key]!
  }

  const elements: SymbolElement[] = []
  for (const child of Array.from(svg.children)) {
    convertElement(child, rootInherited, rootAttrs.transform, elements, ctx, 0)
  }
  if (!elements.length) throw new Error('这份 SVG 里没有可用的图形元素（可能图形都在 defs / 或用 <use> 引用外部文件）')
  if (elements.length > MAX_ELEMENTS) {
    throw new Error(`SVG 图元过多（${elements.length} 条，上限 ${MAX_ELEMENTS}），请先在设计工具里简化或分组导出`)
  }

  const geometry = parseSymbolGeometry({ viewBox, elements })
  if (!geometry) {
    throw new Error('转换结果未通过几何白名单校验（具体原因见控制台），可改用「交给 AI 重画」')
  }
  return {
    geometry,
    skipped: [...ctx.skipped.entries()].map(([name, count]) => ({ name, count })),
    droppedAttrs: ctx.droppedAttrs,
    flattenedGroups: ctx.flattenedGroups,
    inlinedUses: ctx.inlinedUses,
    styleProps: ctx.styleProps,
    cssRules: [...byClass.values()].reduce((sum, rules) => sum + rules.length, 0),
    cssProps: ctx.cssProps,
    unitConversions: ctx.unitConversions,
    normalizedValues: ctx.normalizedValues,
    flattenedSpans: ctx.flattenedSpans,
  }
}
