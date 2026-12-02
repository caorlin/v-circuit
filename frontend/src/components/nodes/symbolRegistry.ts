/**
 * 可重绘符号登记表：shape → 内置几何 / 主题变量 / 展示名。
 *
 * 重绘编辑器（SymbolEditorModal）、节点样式配置页、画布右键菜单都从这里判断
 * 「这个形状能不能重绘、编辑哪份几何、预览时 {{var}} 绑哪些主题 tokens」，
 * 避免能力清单散落在视图里硬编码。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'
import { COMPONENT_GEOMETRY, INCOMPLETE_GEOMETRY } from './componentSymbol'
import { FUSE_GEOMETRY, FUSE_SHAPES } from './fuseSymbol'
import { GROUND_GEOMETRY } from './groundSymbol'
import { RELAY_GEOMETRY } from './relaySymbol'
import { ELEMENT_PLUG_GEOMETRY } from './elementPlugSymbol'
import { JUMP_CAN_GEOMETRY } from './jumpCanSymbol'
import { JUMP_LIN_GEOMETRY } from './jumpLinSymbol'
import { TERMINAL_GEOMETRY } from './terminalSymbol'
import { TWISTED_GEOMETRY } from './twistedSymbol'
import { useNodeTheme } from '@/stores/nodeTheme'
import type { ShapeTokens } from '@/stores/nodeTheme'

export interface EditableSymbol {
  /** 重绘覆盖的登记键（nodeTheme.symbols 的键；保险丝各额定 shape 共用 'fuse'） */
  key: string
  /** 展示名（编辑器标题 / 菜单文案） */
  label: string
  /** 内置兜底几何 */
  builtin: SymbolGeometry
  /** 提供预览/渲染主题变量的 tokens key（缺省 = 几何不含 {{var}}） */
  varThemeKey?: string
}

const REGISTRY: Record<string, EditableSymbol> = {
  'circuit-component': {
    key: 'circuit-component',
    label: '主/次模块',
    builtin: COMPONENT_GEOMETRY,
    varThemeKey: 'circuit-component',
  },
  'circuit-power-box': {
    key: 'circuit-power-box',
    label: '电源框',
    builtin: COMPONENT_GEOMETRY,
    varThemeKey: 'circuit-power-box',
  },
  'circuit-component-incomplete': {
    key: 'circuit-component-incomplete',
    label: '非完整模块',
    builtin: INCOMPLETE_GEOMETRY,
    varThemeKey: 'circuit-component-incomplete',
  },
  'circuit-ground': {
    key: 'circuit-ground',
    label: '搭铁点',
    builtin: GROUND_GEOMETRY,
    varThemeKey: 'circuit-ground',
  },
  'circuit-terminal': {
    key: 'circuit-terminal',
    label: '对接插件',
    builtin: TERMINAL_GEOMETRY,
    varThemeKey: 'circuit-terminal',
  },
  'circuit-element-plug': {
    key: 'circuit-element-plug',
    label: '元件插头',
    builtin: ELEMENT_PLUG_GEOMETRY,
    varThemeKey: 'circuit-element-plug',
  },
  'circuit-jump-can': {
    key: 'circuit-jump-can',
    label: '至CAN转接符',
    builtin: JUMP_CAN_GEOMETRY,
    varThemeKey: 'circuit-jump-can',
  },
  'circuit-jump-lin': {
    key: 'circuit-jump-lin',
    label: '至LIN转接符',
    builtin: JUMP_LIN_GEOMETRY,
    varThemeKey: 'circuit-jump-lin',
  },
  'circuit-twisted': {
    key: 'circuit-twisted',
    label: '双绞线',
    builtin: TWISTED_GEOMETRY,
    varThemeKey: 'circuit-twisted',
  },
  'circuit-relay': {
    key: 'circuit-relay',
    label: '继电器',
    builtin: RELAY_GEOMETRY,
    varThemeKey: 'circuit-relay',
  },
  fuse: { key: 'fuse', label: '保险丝', builtin: FUSE_GEOMETRY },
}

/** X6 shape → 可重绘符号；不可重绘（保险丝盒/线束/绞接点等）返回 undefined */
export function editableSymbolOfShape(shape: string): EditableSymbol | undefined {
  if (REGISTRY[shape]) return REGISTRY[shape]
  if (FUSE_SHAPES.has(shape)) return REGISTRY.fuse
  return undefined
}

/** 全部可重绘符号（校验台等的选项来源，避免清单散落第二处硬编码） */
export function editableSymbolList(): EditableSymbol[] {
  return Object.values(REGISTRY)
}

/** 该符号的主题变量装配（{{stroke}} 等占位 → 当前 tokens 实际值） */
export function symbolVarsOf(target: EditableSymbol): Record<string, string> {
  if (!target.varThemeKey) return {}
  const tokens = useNodeTheme().tokensOf(target.varThemeKey)
  return {
    stroke: tokens.stroke ?? '#000000',
    fill: tokens.fill ?? '#ffffff',
    sw: String(tokens.strokeWidth ?? 1),
    rx: String(tokens.rx ?? 0),
    fc: tokens.fontColor ?? '#000000',
    fs: String(tokens.fontSize ?? 11),
    fw: String(tokens.fontWeight ?? 400),
    ff: tokens.fontFamily ?? 'Microsoft YaHei, PingFang SC, sans-serif',
  }
}

/**
 * 按 X6 shape 取主题变量（画布节点与 SVG 导出共用，避免两处各写一份默认值）。
 * 不可重绘或不含 {{var}} 的形状返回空对象。
 */
export function themeVarsForShape(shape: string): Record<string, string> {
  const target = editableSymbolOfShape(shape)
  return target ? symbolVarsOf(target) : {}
}

/** 与形状样式面板字段一一对应的占位槽（fill/stroke/sw/rx/fc/fs/fw/ff） */
interface StyleSlot {
  varName: 'fill' | 'stroke' | 'sw' | 'rx' | 'fc' | 'fs' | 'fw' | 'ff'
  attrs: string[]
  numeric?: boolean
  match: (el: SymbolElement) => boolean
  apply: (tokens: ShapeTokens, measured: string) => void
}

const STYLE_SLOTS: StyleSlot[] = [
  {
    varName: 'fill',
    attrs: ['fill'],
    match: (el) => el.tag !== 'text',
    apply: (t, v) => (t.fill = v),
  },
  { varName: 'stroke', attrs: ['stroke'], match: () => true, apply: (t, v) => (t.stroke = v) },
  {
    varName: 'sw',
    attrs: ['stroke-width'],
    numeric: true,
    match: () => true,
    apply: (t, v) => (t.strokeWidth = Number(v)),
  },
  {
    varName: 'rx',
    attrs: ['rx', 'ry'],
    numeric: true,
    match: (el) => el.tag === 'rect',
    apply: (t, v) => (t.rx = Number(v)),
  },
  {
    varName: 'fc',
    attrs: ['fill'],
    match: (el) => el.tag === 'text',
    apply: (t, v) => (t.fontColor = v),
  },
  {
    varName: 'fs',
    attrs: ['font-size'],
    numeric: true,
    match: (el) => el.tag === 'text',
    apply: (t, v) => (t.fontSize = Number(v)),
  },
  {
    varName: 'fw',
    attrs: ['font-weight'],
    numeric: true,
    match: (el) => el.tag === 'text',
    apply: (t, v) => (t.fontWeight = Number(v)),
  },
  {
    varName: 'ff',
    attrs: ['font-family'],
    match: (el) => el.tag === 'text',
    apply: (t, v) => (t.fontFamily = v),
  },
]

const SLOT_SKIP = new Set(['none', 'transparent', ''])

/** 取值的比较口径：色值小写，数值去 px 归一；占位符与非法值不参与 */
function canonicalStyleValue(value: string, numeric: boolean): string | null {
  const v = value.trim()
  if (!v || v.includes('{{')) return null
  if (!numeric) return SLOT_SKIP.has(v.toLowerCase()) ? null : v.toLowerCase()
  const n = Number(v.replace(/px$/i, ''))
  return Number.isFinite(n) ? String(n) : null
}

export interface TokenizedGeometry {
  /** 与样式字段同义的属性已换成 {{fill}} 等占位符的几何 */
  geometry: SymbolGeometry
  /** 几何里的实测样式值（回填到项目形状配置） */
  tokens: ShapeTokens
}

/**
 * 把几何中「与形状样式字段同义」的属性 token 化：取各槽位实测字面值的众数
 * 写回项目配置，并把对应属性换成 {{var}} 占位符。
 *
 * 用途：AI 重绘产物默认按图取色（字面值），面板改色对它无效；套用前 token 化
 * 后，生成瞬间的观感仍等于图片（配置被回填成实测值），之后改面板任一项都能
 * 即时换肤。无 varThemeKey 的符号（保险丝，熔丝色另有专门面板）返回 null。
 */
export function tokenizeGeometryToTheme(
  geometry: SymbolGeometry,
  target: EditableSymbol,
): TokenizedGeometry | null {
  if (!target.varThemeKey) return null
  const picked: Partial<Record<StyleSlot['varName'], string>> = {}
  const tokens: ShapeTokens = {}
  for (const slot of STYLE_SLOTS) {
    const counts = new Map<string, number>()
    for (const el of geometry.elements) {
      if (!slot.match(el)) continue
      for (const attr of slot.attrs) {
        const raw = el.attrs[attr]
        if (raw == null) continue
        const key = canonicalStyleValue(raw, !!slot.numeric)
        if (key != null) counts.set(key, (counts.get(key) ?? 0) + 1)
      }
    }
    let best: string | undefined
    let bestCount = 0
    for (const [key, count] of counts) {
      // 并列取先出现的：Map 保持插入序 = 几何书写序
      if (count > bestCount) {
        best = key
        bestCount = count
      }
    }
    if (best == null) continue
    picked[slot.varName] = best
    slot.apply(tokens, best)
  }
  if (Object.keys(picked).length === 0) return null

  const elements = geometry.elements.map((el) => {
    const attrs: Record<string, string> = {}
    for (const [attr, value] of Object.entries(el.attrs)) {
      let next = value
      for (const slot of STYLE_SLOTS) {
        if (!slot.attrs.includes(attr) || !slot.match(el)) continue
        const key = canonicalStyleValue(value, !!slot.numeric)
        if (key != null && key === picked[slot.varName]) {
          next = `{{${slot.varName}}}`
          break
        }
      }
      attrs[attr] = next
    }
    return el.text != null ? { tag: el.tag, attrs, text: el.text } : { tag: el.tag, attrs }
  })
  return { geometry: { viewBox: geometry.viewBox, elements }, tokens }
}
