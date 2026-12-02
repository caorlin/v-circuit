import { reactive, watch } from 'vue'
import { FUSE_SPEC, fuseColorOf } from '@/components/nodes/fuseSymbol'
import {
  RELAY_BOX_FILL,
  RELAY_SHELL_STROKE_WIDTH,
  RELAY_STROKE,
  RELAY_TEXT_COLOR,
} from '@/components/nodes/relaySymbol'
import { useProjectStore } from '@/stores/project'
import { ptToUnit } from '@/constants/units'
import type { SymbolGeometry } from '@/components/nodes/symbolElement'

/**
 * 节点样式主题（按项目隔离）。
 *
 * 为什么是模块级 reactive 单例而不是 Pinia / provide-inject：
 * x6-vue-shape 把节点组件渲染在独立 Vue app 里（不在主组件树上），
 * 只有模块级单例能同时被「画布节点组件 / 节点样式编辑器 / SVG 导出」三方消费，
 * 且主题一变所有引用它的组件自动重渲染（切换项目即整图换肤）。
 *
 * 每个项目的样式（形状 tokens / 熔丝色 / 重绘几何）以「与默认主题的差异」按项目 id
 * 分桶持久化在 localStorage；项目切换由 {@code bindProjectTheme()} 监听并换桶。
 * 后端内容接口就绪后，把 persist / applySnapshot 换成服务端读写即可，消费方无感。
 */

/** 单个形状的可主题化样式 tokens（缺省字段回落默认主题） */
export interface ShapeTokens {
  /** 填充/背景色 */
  fill?: string
  /** 线条/边框色 */
  stroke?: string
  /** 描边宽度（仅框类形状） */
  strokeWidth?: number
  /** 圆角（仅框类形状） */
  rx?: number
  /** 文字颜色 */
  fontColor?: string
  /** 文字字号 */
  fontSize?: number
  /** 文字字重 */
  fontWeight?: number
  /** 文字字体（完整 CSS 字体栈，如 'Microsoft YaHei', 'PingFang SC', sans-serif） */
  fontFamily?: string
  /** 连线外径（pt）：单色线的线宽，双色线的外层色线宽 */
  outerWidth?: number
  /** 连线内径（pt）：双色线的内层色线宽，须小于外径（画布按线宽大小区分内外层） */
  innerWidth?: number
}

/** 连线样式的 tokens 键（不是节点形状，独立成项，画布与配置页共用） */
export const WIRE_STYLE_KEY = 'circuit-wire'

/** 默认字体栈：与导出侧原常量同族（带引号写法），接入后画布与导出观感都不变 */
export const DEFAULT_FONT_FAMILY = "'Microsoft YaHei', 'PingFang SC', sans-serif"

/** 字体下拉可选项（值为完整字体栈：不依赖系统装了哪套，渲染与导出一致） */
export const FONT_FAMILY_OPTIONS = [
  { label: '微软雅黑', value: "'Microsoft YaHei', 'PingFang SC', sans-serif" },
  { label: '苹方', value: "'PingFang SC', 'Microsoft YaHei', sans-serif" },
  { label: '宋体', value: 'SimSun, serif' },
  { label: '黑体', value: 'SimHei, sans-serif' },
  { label: 'Arial', value: 'Arial, Helvetica, sans-serif' },
  { label: 'Times New Roman', value: "'Times New Roman', Times, serif" },
  { label: 'Courier New', value: "'Courier New', Courier, monospace" },
  { label: '等宽（JetBrains Mono）', value: "'JetBrains Mono', Consolas, monospace" },
]

/** 可主题化形状的元信息（编辑器按它渲染字段与预览尺寸） */
export interface ShapeThemeMeta {
  /** 主题 key（= X6 shape 名；电源框是逻辑变体，无独立 shape） */
  key: string
  /** 展示名 */
  label: string
  /** 该形状开放编辑的字段 */
  fields: Array<keyof ShapeTokens>
  /** 预览尺寸（= 注册尺寸） */
  preview: { width: number; height: number }
}

const BOX_FIELDS: Array<keyof ShapeTokens> = [
  'fill',
  'stroke',
  'strokeWidth',
  'rx',
  'fontColor',
  'fontSize',
  'fontWeight',
  'fontFamily',
]

/** 默认主题：取值与重构前各组件的硬编码规范色一致，保证接入后视觉零变化 */
export const DEFAULT_NODE_THEME: Record<string, ShapeTokens> = {
  'circuit-component': {
    fill: '#c5e5f6',
    stroke: '#040000',
    strokeWidth: 1,
    rx: 0,
    fontColor: '#000000',
    fontSize: 11,
    fontWeight: 400,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  'circuit-power-box': {
    fill: '#dbdddd',
    stroke: '#040000',
    strokeWidth: 1,
    rx: 0,
    fontColor: '#000000',
    fontSize: 11,
    fontWeight: 400,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  'circuit-component-incomplete': {
    fill: '#c5e5f6',
    stroke: '#040000',
    strokeWidth: 1,
    rx: 0,
    fontColor: '#000000',
    fontSize: 11,
    fontWeight: 400,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  // 继电器：只开放外壳底色、线条色、外框线宽、文字色四项，
  // 默认值直接取符号模块的规范常量，避免两处各写一份会漂
  'circuit-relay': {
    fill: RELAY_BOX_FILL,
    stroke: RELAY_STROKE,
    strokeWidth: RELAY_SHELL_STROKE_WIDTH,
    fontColor: RELAY_TEXT_COLOR,
  },
  fuse_box: {
    fill: '#dbdddd',
    stroke: '#000000',
    strokeWidth: 1,
    rx: 0,
    fontColor: '#374151',
    fontSize: 12,
    fontWeight: 700,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  'circuit-ground': {
    stroke: '#111827',
    fontColor: '#111827',
    fontSize: 9,
    fontWeight: 600,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  'circuit-terminal': {
    stroke: '#111827',
    fontColor: '#111827',
    fontSize: 10,
    fontWeight: 400,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  // 元件插头（对接插件的同族插入本体）：结构与对接插件同款，tokens 同构
  'circuit-element-plug': {
    stroke: '#111827',
    fontColor: '#111827',
    fontSize: 10,
    fontWeight: 400,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  // 至CAN/LIN 转接符：只有线色与说明文字，tokens 与对接插件同构
  'circuit-jump-can': {
    stroke: '#111827',
    fontColor: '#111827',
    fontSize: 10,
    fontWeight: 400,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  'circuit-jump-lin': {
    stroke: '#111827',
    fontColor: '#111827',
    fontSize: 10,
    fontWeight: 400,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  'circuit-twisted': { stroke: '#123c5c' },
  'circuit-power': {
    stroke: '#111827',
    fontColor: '#111827',
    fontSize: 10,
    fontWeight: 400,
    fontFamily: DEFAULT_FONT_FAMILY,
  },
  // 连线：外径 3（单色线与双色外层）、内径 0.8（双色芯线），用户指定的标准线宽
  [WIRE_STYLE_KEY]: { outerWidth: 3, innerWidth: 0.8 },
}

/** 编辑器左侧形状清单（顺序即展示顺序） */
export const THEME_SHAPE_META: ShapeThemeMeta[] = [
  { key: 'circuit-component', label: '主/次模块', fields: BOX_FIELDS, preview: { width: 140, height: 100 } },
  { key: 'circuit-power-box', label: '电源框', fields: BOX_FIELDS, preview: { width: 220, height: 60 } },
  {
    key: 'circuit-component-incomplete',
    label: '非完整模块',
    fields: BOX_FIELDS,
    preview: { width: 140, height: 100 },
  },
  {
    // 引脚号与器件名的字号/字体在规范里是两个值（6.14 / 8），合并成一个 fontSize 会失真，
    // 所以继电器只开放四项无损字段；要再细控需要加继电器专属 tokens 槽（含后端 DTO）
    key: 'circuit-relay',
    label: '继电器',
    fields: ['fill', 'stroke', 'strokeWidth', 'fontColor'],
    preview: { width: 221.66, height: 77.52 },
  },
  { key: 'fuse_box', label: '保险丝盒', fields: BOX_FIELDS, preview: { width: 200, height: 104 } },
  {
    key: 'circuit-ground',
    label: '搭铁点',
    fields: ['stroke', 'fontColor', 'fontSize', 'fontWeight', 'fontFamily'],
    preview: { width: 19.476, height: 6.068 },
  },
  {
    key: 'circuit-terminal',
    label: '对接插件',
    fields: ['stroke', 'fontColor', 'fontSize', 'fontFamily'],
    preview: { width: 11.12, height: 27.912 },
  },
  {
    key: 'circuit-element-plug',
    label: '元件插头',
    fields: ['stroke', 'fontColor', 'fontSize', 'fontFamily'],
    preview: { width: 12, height: 21 },
  },
  {
    key: 'circuit-jump-can',
    label: '至CAN转接符',
    fields: ['stroke', 'fontColor', 'fontSize', 'fontFamily'],
    preview: { width: 102, height: 13 },
  },
  {
    key: 'circuit-jump-lin',
    label: '至LIN转接符',
    fields: ['stroke', 'fontColor', 'fontSize', 'fontFamily'],
    preview: { width: 23, height: 13 },
  },
  { key: 'circuit-twisted', label: '双绞线', fields: ['stroke'], preview: { width: 120, height: 28 } },
  {
    // 电源节点（30 常电 + IG 点火回路，每根一线左端标线号）。shape 原名 circuit-harness，
    // 2026-09-23 改名 circuit-power；已存图 JSON 里的旧名在载入时由
    // CircuitDiagramViewer 的 LEGACY_SHAPE_ALIASES 归一化。
    // 主题 key 与 shape 同名，别切到 circuit-power-box（那是单点灰框电源的样式桶）
    key: 'circuit-power',
    label: '电源',
    fields: ['stroke', 'fontColor', 'fontSize', 'fontFamily'],
    preview: { width: 320, height: 108 },
  },
]

const cloneTokens = (tokens: ShapeTokens): ShapeTokens => JSON.parse(JSON.stringify(tokens))

const cloneSymbols = (symbols: Record<string, SymbolGeometry>): Record<string, SymbolGeometry> =>
  JSON.parse(JSON.stringify(symbols))

const cloneGeometry = (geometry: SymbolGeometry): SymbolGeometry =>
  JSON.parse(JSON.stringify(geometry))

/** 单个项目的样式快照：只存与默认主题的差异，默认主题演进时未改字段自动跟随 */
export interface ProjectThemeSnapshot {
  /** 形状 tokens 覆盖（仅存被改过的字段） */
  tokens: Record<string, ShapeTokens>
  /** 熔丝色覆盖（shape → 颜色） */
  fuseColors: Record<string, string>
  /** 重绘几何覆盖（登记键 → 几何） */
  symbols: Record<string, SymbolGeometry>
}

/** 样式持久化键（值 = { [projectId]: ProjectThemeSnapshot }） */
const STORAGE_KEY = 'v_circuit_node_theme'
/** 未选项目时的兜底分桶 */
const DEFAULT_PROJECT_KEY = '__default__'

function readSnapshots(): Record<string, ProjectThemeSnapshot> {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    const parsed = raw ? JSON.parse(raw) : {}
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch {
    return {}
  }
}

/** 完整默认主题（每形状独立克隆，避免共享引用被改写） */
function defaultTokens(): Record<string, ShapeTokens> {
  return Object.fromEntries(
    Object.entries(DEFAULT_NODE_THEME).map(([key, value]) => [key, cloneTokens(value)]),
  )
}

const emptySnapshot = (): ProjectThemeSnapshot => ({ tokens: {}, fuseColors: {}, symbols: {} })

const state = reactive({
  /** 当前项目样式分桶键（项目 id 字符串；未选项目为 __default__） */
  projectKey: DEFAULT_PROJECT_KEY,
  /** 全部项目的样式快照（启动读自 localStorage，写回持久化） */
  snapshots: readSnapshots(),
  /** 当前生效主题（完整 tokens，未覆盖字段即默认值） */
  tokens: defaultTokens(),
  /** 当前项目熔丝色覆盖（shape → 颜色），空 = 全部走 FUSE_SPEC 登记色 */
  fuseColors: {} as Record<string, string>,
  /** 当前项目重绘几何覆盖（登记键 → 几何），空 = 全部走内置符号库几何 */
  symbols: {} as Record<string, SymbolGeometry>,
  /** 服务端标准明细已下发的符号登记键（标记来源提示用） */
  serverSymbolKeys: new Set<string>(),
})

/** 当前项目快照的独立副本（改完经 writeSnapshot 落盘，避免直接改 state.snapshots） */
function snapshotOf(key: string): ProjectThemeSnapshot {
  const snap = state.snapshots[key]
  return {
    tokens: { ...(snap?.tokens ?? {}) },
    fuseColors: { ...(snap?.fuseColors ?? {}) },
    symbols: { ...(snap?.symbols ?? {}) },
  }
}

function isEmptySnapshot(snap: ProjectThemeSnapshot): boolean {
  return (
    Object.keys(snap.tokens).length === 0 &&
    Object.keys(snap.fuseColors).length === 0 &&
    Object.keys(snap.symbols).length === 0
  )
}

/** 写入当前项目分桶并持久化（空快照直接删桶；存储异常只影响持久化，不阻断内存态） */
function writeSnapshot(snap: ProjectThemeSnapshot) {
  const next = { ...state.snapshots }
  if (isEmptySnapshot(snap)) delete next[state.projectKey]
  else next[state.projectKey] = snap
  state.snapshots = next
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state.snapshots))
  } catch {
    // 隐私模式 / 配额不足：内存态继续可用
  }
}

/** 应用某项目的样式桶（默认主题 + 覆盖项） */
function applySnapshot(key: string) {
  state.projectKey = key
  const snap = state.snapshots[key]
  const tokens = defaultTokens()
  for (const [shape, patch] of Object.entries(snap?.tokens ?? {})) {
    tokens[shape] = { ...(tokens[shape] ?? {}), ...patch }
  }
  state.tokens = tokens
  state.fuseColors = { ...(snap?.fuseColors ?? {}) }
  state.symbols = { ...(snap?.symbols ?? {}) }
  state.serverSymbolKeys = new Set()
}

/** 切换当前项目样式桶（画布与编辑器即时换肤） */
function switchProject(projectId: string | number | null | undefined) {
  const key = projectId == null || projectId === '' ? DEFAULT_PROJECT_KEY : String(projectId)
  if (key !== state.projectKey) applySnapshot(key)
}

/**
 * 把主题绑到「当前项目」：启动即套用该项目样式，之后项目一换样式跟着换
 * （顶部项目下拉 → projectStore.currentProjectId → 这里）。
 * nodeTheme 是模块级单例，取 store 需要已安装的 pinia，故由 main.ts 在 app.use(pinia) 之后调用。
 */
export function bindProjectTheme() {
  const projectStore = useProjectStore()
  watch(() => projectStore.currentProjectId, (id) => switchProject(id), { immediate: true })
}

/** 保险丝额定色的默认值表（编辑器展示用），来自符号模块的登记色 */
const FUSE_COLOR_DEFAULTS: Record<string, string> = Object.fromEntries(
  Object.entries(FUSE_SPEC).map(([shape, spec]) => [shape, spec.color]),
)

/** 保险丝形状的展示名（编辑器行标签） */
export const FUSE_COLOR_LABELS: Record<string, string> = {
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

/**
 * 熔丝色解析：项目覆盖优先，回落符号模块的登记色逻辑（登记色 → 节点 data → 大容量白）。
 * 画布 `FuseNode.vue` 与导出 `svg-export.ts` 都从这里取色，保证两端一致。
 */
export function resolveFuseColor(shape: string, data: Record<string, unknown> = {}): string {
  return state.fuseColors[shape] ?? fuseColorOf(shape, data as Record<string, any>)
}

/**
 * 白线内径（pt）：标准 1.2.1(1) —— 白线**本体 2pt 白**，压在**3pt 黑衬底**之上，
 * 否则白线在白底上看不见。外径沿用 {@link resolveWireWidths} 的 outer（3pt）。
 */
export const WHITE_WIRE_INNER_PT = 2

/**
 * 连线标准线宽 —— 返回**画布单位**。
 *
 * 配置里存的是 **pt**（标准配置页字段就叫「外径 (pt) / 内径 (pt)」，后端 DTO 注释同此），
 * 而画布 1 单位 = 0.25mm ≠ 1pt，所以这里统一用 {@link ptToUnit} 换算：
 * 外径 = 单色线与双色外层（标准 3pt ≈ 4.23 单位），内径 = 双色内层（标准 0.8pt ≈ 1.13 单位）。
 * 不换算的话，3 只会画成 0.75mm = 2.13pt（导出到 Illustrator 里量得出来偏细）。
 *
 * `whiteInner` 是白线本体宽度（2pt），白线的黑衬底用 `outer`。
 * 画布加线、双色化与线宽同步共用这一处取值，缺字段回落默认主题。
 */
export function resolveWireWidths(): { outer: number; inner: number; whiteInner: number } {
  const tokens = state.tokens[WIRE_STYLE_KEY] ?? {}
  const base = DEFAULT_NODE_THEME[WIRE_STYLE_KEY] ?? {}
  return {
    outer: ptToUnit(tokens.outerWidth ?? base.outerWidth ?? 3),
    inner: ptToUnit(tokens.innerWidth ?? base.innerWidth ?? 0.8),
    whiteInner: ptToUnit(WHITE_WIRE_INNER_PT),
  }
}

/** 主题读写。所有消费方（组件/编辑器/导出）共用同一份 state。 */
export function useNodeTheme() {
  /** 某形状的当前 tokens（响应式引用，组件内放进 computed 即自动换肤） */
  const tokensOf = (key: string): ShapeTokens => state.tokens[key] ?? {}

  /** 某形状当前与默认主题的样式差集（空对象 = 与默认一致，可直接作为服务端保存载荷） */
  const shapeStyleDiff = (key: string): ShapeTokens => {
    const base = (DEFAULT_NODE_THEME[key] ?? {}) as Record<string, unknown>
    const diff: ShapeTokens = {}
    for (const [field, value] of Object.entries(tokensOf(key))) {
      if (base[field] !== value) (diff as Record<string, unknown>)[field] = value
    }
    return diff
  }

  /** 合并写入某形状的部分 tokens（只把与默认不同的字段记进当前项目桶） */
  const setTokens = (key: string, patch: ShapeTokens) => {
    state.tokens[key] = { ...tokensOf(key), ...patch }
    const snap = snapshotOf(state.projectKey)
    const diff = shapeStyleDiff(key)
    if (Object.keys(diff).length) snap.tokens[key] = diff
    else delete snap.tokens[key]
    writeSnapshot(snap)
  }

  /** 某形状是否被改过（与默认主题逐字段比对） */
  const isShapeDirty = (key: string): boolean => {
    const base = DEFAULT_NODE_THEME[key] ?? {}
    return JSON.stringify(tokensOf(key)) !== JSON.stringify(base)
  }

  /** 当前项目内恢复某形状为默认 */
  const resetShape = (key: string) => {
    const base = DEFAULT_NODE_THEME[key]
    if (!base) return
    state.tokens[key] = cloneTokens(base)
    const snap = snapshotOf(state.projectKey)
    delete snap.tokens[key]
    writeSnapshot(snap)
  }

  /** 当前项目的全部改动恢复默认（含熔丝色与重绘几何） */
  const resetAll = () => {
    writeSnapshot(emptySnapshot())
    applySnapshot(state.projectKey)
  }

  /**
   * 项目级重绘几何：登记键（symbolRegistry 的 key）→ 覆盖几何。
   * 消费优先级：节点 data.symbol → 这里的项目覆盖 → 组件内置几何。
   */
  const symbolOf = (key: string): SymbolGeometry | undefined => state.symbols[key]
  const setSymbol = (key: string, geometry: SymbolGeometry) => {
    state.symbols = { ...state.symbols, [key]: cloneGeometry(geometry) }
    const snap = snapshotOf(state.projectKey)
    snap.symbols = cloneSymbols(state.symbols)
    writeSnapshot(snap)
  }
  const resetSymbol = (key: string) => {
    const next = { ...state.symbols }
    delete next[key]
    state.symbols = next
    const snap = snapshotOf(state.projectKey)
    delete snap.symbols[key]
    writeSnapshot(snap)
  }

  /**
   * 服务端标准明细已下发的符号登记键（由 stores/standardSync 写入，「已重绘」标记来源提示用）。
   * 只读展示，不参与渲染判定 —— 渲染看 symbolOf。
   */
  const setServerSymbolKeys = (keys: Set<string>) => {
    state.serverSymbolKeys = keys
  }

  /** 保险丝色：覆盖项、设置、单色恢复（均为当前项目） */
  const fuseOverrides = (): Record<string, string> => state.fuseColors
  const setFuseColor = (shape: string, color: string) => {
    state.fuseColors = { ...state.fuseColors, [shape]: color }
    const snap = snapshotOf(state.projectKey)
    snap.fuseColors = { ...state.fuseColors }
    writeSnapshot(snap)
  }
  const resetFuseColor = (shape: string) => {
    const next = { ...state.fuseColors }
    delete next[shape]
    state.fuseColors = next
    const snap = snapshotOf(state.projectKey)
    delete snap.fuseColors[shape]
    writeSnapshot(snap)
  }
  const fuseDefaultColor = (shape: string): string => FUSE_COLOR_DEFAULTS[shape] ?? '#ffffff'

  return {
    tokensOf,
    setTokens,
    shapeStyleDiff,
    isShapeDirty,
    resetShape,
    resetAll,
    fuseOverrides,
    setFuseColor,
    resetFuseColor,
    fuseDefaultColor,
    symbolOf,
    setSymbol,
    resetSymbol,
    setServerSymbolKeys,
    serverSymbolKeys: (): Set<string> => state.serverSymbolKeys,
  }
}
