/**
 * 模块框端口的「mini 元件插头」（连接桩替换版本，2026-10-16 用户要求）。
 *
 * 需求：主模块 / 非完整模块（截图中那种矩形元件框）的连接桩不再画淡蓝圆环，
 * 而是画一个**小尺寸的元件插头符号**——**圆头端（外壳/拱）朝外迎着导线、引线端朝模块框**
 * （引线末端正好落在端口连接点，即框边）：
 *   - 上边端口（top）：**不翻转**——符号库标准朝向（圆头朝上、引线朝下），与参考图一致；
 *   - 下边端口（bottom）：插头**翻转**（圆头朝下）——「连接桩在下的要翻转」（用户原话口径）；
 *   - 左边/右边（left/right）：圆头朝左 / 朝右。即「圆头指向 = 端口所在边朝外」。
 *
 * ⚠️ 朝向口径修正（2026-10-16，用户指「朝向反了」）：第一版把**引线**朝外（上桩引线朝上），
 * 与参考图正好相反。参考图=标准朝向（圆头在上、拱紧贴导线环）贴在上桩、翻转只用于下桩；
 * 判定特征：紧贴导线一端的应是**拱/圆头**，引线是另一端的细线、末端贴框边。
 *
 * 单一数据源：`addX6Node`（载入后端数据/老图）与 `buildPalettePorts`（调色板放置）
 * 共用本模块的 {@link MODULE_PLUG_PORT_GROUPS}，与 relayPorts / harnessPorts 同一模式。
 *
 * 图形与几何：复用 `elementPlugSymbol.ts` 的内置图元（viewBox 7.88×13.99，1 单位 = 1pt），
 * 按 {@link MODULE_PLUG_HEIGHT} 等比缩放，用**元素级 transform** 摆进端口本地坐标系
 * （原点 = 连接点；插头画在端口**外侧**窗口，如 top 为 [-W/2, W/2]×[-H, 0]）。
 *
 * 变换推导（内容按 {@link centerizeGeometry} 坐标居中于原点后，记 s = H/13.99；
 * `translate T scale S rotate R` 从右往左作用）：
 *   - 内容缩放后范围 [±W/2]×[±H/2]；rot = 把符号绕中心转到「圆头朝外」的角度；
 *   - T = 目标窗口中心（相对连接点），旋转 = 符号绕中心转到「圆头朝外」：
 *       top（圆头朝上）:   (0, -H/2)，不旋转；
 *       bottom（翻转）:    (0, +H/2) + rotate(180)；
 *       left（圆头朝左）:  (-H/2, 0) + rotate(-90)；
 *       right（圆头朝右）: (+H/2, 0) + rotate(90)。
 *   - 复测：引线末端（几何 y=13.99 / x=3.95）经旋转平移后落在 x/y = 0（= 连接点）；
 *     圆头顶点（几何 y=0）落在 ±H 端（窗口外缘）。
 *   - ⚠️ 内容**必须以原点为中心**（改数值、不是加 transform）：X6 的 `center` 锚按
 *     `getBBoxV2`（只读 attrs 数值）算 bbox，左上角起画会平移整条边的锚点 —— 见 centerizeGeometry。
 *
 * 导线关系：导线锚点仍是端口连接点（框边点）——导线端头取「导线 × 命中盘」交点（命中区
 * 外缘 = 圆头顶端近旁，蓝色端点手柄所在处）；插头引线末端贴框边落在连接点上。命中盘与
 * 导线端点均**不随朝向变化**（只有符号内部图形翻转），无需改路由/数据。
 *
 * ⚠️ 命中盘 `portHit` 是一个透明 rect（magnet），**放在 markup 最末 = 最上层**：
 * 鼠标落在插头任何可见部位（白壳/黑芯）都必须命中 magnet，否则「从端口拖线」会
 * 被图形元素挡住。用 **rect**（而非 circle）还顺带避开 `.x6-port:hover circle`
 * 的 hover 蓝点（那是圆环端口时代的反馈，插头不需要）。
 */
import { Graph } from '@antv/x6'
import { ELEMENT_PLUG_ELEMENTS, ELEMENT_PLUG_VIEWBOX } from './elementPlugSymbol'
import type { SymbolElement } from './symbolElement'

/**
 * mini 插头总高（画布单位；宽按内置比例 7.88 : 13.99 派生）。
 * 取值依据：用户参考图里插头约占模块框高（100 单位）的 1/6 ≈ 16~17；12 会显得细弱。
 */
export const MODULE_PLUG_HEIGHT = 16

/**
 * 连接桩是 mini 插头的形状。单一判据：viewer 用它决定端口分组（{@link MODULE_PLUG_PORT_GROUPS}），
 * 路由（`utils/edge-router.ts`）用它决定「导线必须沿轴向朝外先离开插头」。
 *
 * 含**保险丝盒（`fuse_box`）**：用户要求「fuse_box 的连接桩改成和 circuit-component 一样的形式」
 * —— 盒边四个方向的连接桩同样渲染为 mini 插头（尺寸按 fuse_box 自身宽高由端口布局均分）。
 */
const MODULE_PLUG_SHAPES = new Set(['circuit-component', 'circuit-component-incomplete', 'fuse_box'])

export function isModulePlugShape(shape: unknown): boolean {
  return typeof shape === 'string' && MODULE_PLUG_SHAPES.has(shape)
}

const VW = ELEMENT_PLUG_VIEWBOX.width
const VH = ELEMENT_PLUG_VIEWBOX.height
/** 缩放系数 */
const PS = MODULE_PLUG_HEIGHT / VH
/** 插头宽（变换后） */
const PW = VW * PS

/** 端口层不接主题 token，线色与内置几何的既定值一致（与此前端口圆点写死 #8aa2c8 同理） */
const PLUG_STROKE = '#111827'

/** 数值格式化：收敛到 4 位小数（缩放系数是无限小数，避免 transform 字符串过长） */
const fmt = (n: number) => String(Number(n.toFixed(4)))

/** 把几何里的 `{{stroke}}` 占位绑定为端口线色 */
function bindStroke(attrs: Record<string, string>): Record<string, string> {
  const out: Record<string, string> = {}
  for (const [k, v] of Object.entries(attrs)) out[k] = v.replace(/\{\{stroke\}\}/g, PLUG_STROKE)
  return out
}

/**
 * 几何「坐标居中化」：把内置几何的**坐标数值本身**平移 (−VW/2, −VH/2)，
 * 使其 bbox 中心落在原点（端口连接点）。
 *
 * ⚠️ 为什么必须改数值、而不能只加 transform —— 这是 X6 的一个"性能优化"陷阱：
 * 锚点 bbox 的唯一口径是 `Util.getBBoxV2(elem)`，它**只按元素的 attrs 数值算几何**，
 * 源码里对 transform 的处理分支被**整段注释掉**了（"reduce DOM API calls"）。
 * 实测：给子元素加 transform 后 DOM `getBBox()` 已归零，但 X6 侧纹丝不动、锚点照偏。
 * 于是：
 *   - path：平移**首个绝对坐标**（`M x y`；其余命令是相对的，自动跟随）；
 *   - rect / line：数值属性逐项平移；
 *   - 坐标只有 0.8/0.85pt 级的小数，用 4 位小数收敛。
 */
function centerizeGeometry(el: SymbolElement): Record<string, string> {
  const dx = VW / 2
  const dy = VH / 2
  const attrs: Record<string, string> = { ...el.attrs }
  const shift = (v: string, d: number) => String(Number((parseFloat(v) - d).toFixed(4)))
  if (el.tag === 'path' && typeof attrs.d === 'string') {
    attrs.d = attrs.d.replace(/^M([-\d.]+)[ ,]+([-\d.]+)/, (_m, x: string, y: string) =>
      `M${shift(x, dx)} ${shift(y, dy)}`,
    )
  }
  if (el.tag === 'rect') {
    attrs.x = shift(attrs.x ?? '0', dx)
    attrs.y = shift(attrs.y ?? '0', dy)
  }
  if (el.tag === 'line') {
    attrs.x1 = shift(attrs.x1 ?? '0', dx)
    attrs.y1 = shift(attrs.y1 ?? '0', dy)
    attrs.x2 = shift(attrs.x2 ?? '0', dx)
    attrs.y2 = shift(attrs.y2 ?? '0', dy)
  }
  return attrs
}

/**
 * 内置几何的四个图元（外壳 / 黑芯 / 拱 / 引线），每个都做 **坐标居中化**
 * （见 {@link centerizeGeometry} 注释：X6 的锚点 bbox 按 attrs 数值算、不读 transform，
 * 必须让几何数值本身以原点为中心）。
 * ⚠️ 按 **class 提取**（不是按 tag 顺序）：外壳是 `path`（白色圆头本体，`plug-shell`）、
 * 黑芯是 `rect`（`plug-core`）；拱与引线的 class 同为 `plug-line`，按 tag 区分
 * （拱 = path、引线 = line）。markup 的元素 tag 必须与几何 tag 一致：
 *   shell → path、core → rect、arch → path、lead → line。
 */
const PARTS = (() => {
  const byClass = (cls: string, tag?: string) =>
    ELEMENT_PLUG_ELEMENTS.find((e) => e.attrs.class === cls && (!tag || e.tag === tag))
  const centered = (el: SymbolElement | undefined) => bindStroke(centerizeGeometry(el ?? { tag: 'rect', attrs: {} }))
  return {
    shell: centered(byClass('plug-shell')),
    core: centered(byClass('plug-core')),
    arch: centered(byClass('plug-line', 'path')),
    lead: centered(byClass('plug-line', 'line')),
  }
})()

/** 端口标记结构：mini 插头（嵌套 4 图元，tag 与几何一一对应）→ label / defLabel → 命中盘（最上层） */
export const MODULE_PLUG_PORT_MARKUP = [
  {
    tagName: 'g',
    selector: 'plug',
    children: [
      { tagName: 'path', selector: 'plugShell' },
      { tagName: 'rect', selector: 'plugCore' },
      { tagName: 'path', selector: 'plugArch' },
      { tagName: 'line', selector: 'plugLead' },
    ],
  },
  { tagName: 'text', selector: 'label' },
  { tagName: 'text', selector: 'defLabel' },
  { tagName: 'rect', selector: 'portHit' },
]

/** 端口标签公共样式（与查看器 PORT_LABEL_ATTRS 同口径：白描边光晕、不吃指针事件） */
const LABEL_ATTRS = {
  fontSize: 9,
  fill: '#000000',
  textVerticalAnchor: 'middle',
  pointerEvents: 'none',
  paintOrder: 'stroke',
  stroke: '#ffffff',
  strokeWidth: 2.4,
  strokeLinejoin: 'round',
}

/**
 * 朝向 → 元素级 transform 与命中盘窗口。
 *
 * ⚠️ 端口锚点 = **插头头部（圆头尖端）**，不在框边上：导线要接在「头上」而不是节点边线上
 * （2026-10-16 用户反馈）。锚点相对框边**外移 {@link MODULE_PLUG_HEIGHT}**，插头本体画在
 * 锚点内侧（窗口 [−H, 0]，插头引线末端因此仍贴框边），于是导线端点、蓝色端点手柄与命中盘
 * 都落在圆头尖端。坐标以锚点为原点，推导（内容已按 {@link centerizeGeometry} 居中于原点，
 * 缩放后范围 [±W/2]×[±H/2]）：
 *   top（锚在上、圆头朝上）:   窗口 [0, +H]，中心 (0, +H/2) → translate(0,H/2) scale
 *   bottom（锚在下、圆头朝下）: 窗口 [-H, 0]，中心 (0, -H/2) → translate(0,-H/2) scale rotate(180)
 *   left（锚在左、圆头朝左）:   窗口 [0, +H]，中心 (+H/2, 0) → translate(H/2,0) scale rotate(-90)
 *   right（锚在右、圆头朝右）:  窗口 [-H, 0]，中心 (-H/2, 0) → translate(-H/2,0) scale rotate(90)
 * （H/2 = VH/2·PS；rotate 正角 = 顺时针，引线朝下 → 90° 朝左 / -90° 朝右。）
 * 命中盘不在插头 g 内（端口坐标系），窗口直接写绝对范围，不随居中变化。
 */
const FRAMES: Record<string, { tf: string; hit: Record<string, string> }> = {
  top: {
    // 不翻转：圆头朝上（朝外、落在锚点上）、引线朝下（末端贴框边）
    tf: `translate(0 ${fmt((VH / 2) * PS)}) scale(${fmt(PS)})`,
    hit: { x: fmt(-PW / 2), y: '0', width: fmt(PW), height: fmt(MODULE_PLUG_HEIGHT) },
  },
  bottom: {
    // 翻转（180°）：圆头朝下（朝外、落在锚点上）——「连接桩在下的要翻转」
    tf: `translate(0 ${fmt((-VH / 2) * PS)}) scale(${fmt(PS)}) rotate(180)`,
    hit: { x: fmt(-PW / 2), y: fmt(-MODULE_PLUG_HEIGHT), width: fmt(PW), height: fmt(MODULE_PLUG_HEIGHT) },
  },
  left: {
    // 圆头朝左（朝外、落在锚点上）
    tf: `translate(${fmt((VH / 2) * PS)} 0) scale(${fmt(PS)}) rotate(-90)`,
    hit: { x: '0', y: fmt(-PW / 2), width: fmt(MODULE_PLUG_HEIGHT), height: fmt(PW) },
  },
  right: {
    // 圆头朝右（朝外、落在锚点上）
    tf: `translate(${fmt((-VH / 2) * PS)} 0) scale(${fmt(PS)}) rotate(90)`,
    hit: { x: fmt(-MODULE_PLUG_HEIGHT), y: fmt(-PW / 2), width: fmt(MODULE_PLUG_HEIGHT), height: fmt(PW) },
  },
}

/** 单组 attrs：插头图元（共享 transform）+ 命中盘 + 文字布局 */
function groupAttrs(orientation: 'top' | 'bottom' | 'left' | 'right', label: Record<string, any>, defLabel: Record<string, any>) {
  const frame = FRAMES[orientation]!
  return {
    plug: { transform: frame.tf },
    plugShell: { ...PARTS.shell },
    plugCore: { ...PARTS.core },
    plugArch: { ...PARTS.arch },
    plugLead: { ...PARTS.lead },
    label: { ...LABEL_ATTRS, ...label },
    defLabel: { ...LABEL_ATTRS, ...defLabel },
    // 命中盘：透明 + 可命中 + magnet（拖线入口）；放 markup 末位 = 盖在插头图形之上
    portHit: {
      ...frame.hit,
      fill: 'transparent',
      stroke: 'none',
      magnet: true,
      'pointer-events': 'all',
    },
  }
}

/**
 * 端口锚点外移量：**插头头部（圆头尖端）**相对框边的距离 = mini 插头总高。
 * 见 {@link FRAMES} 的说明——导线要落在头上，不在节点边线上。
 */
const PLUG_OUTSET = MODULE_PLUG_HEIGHT

/** 方向 → 端口布局注册名（自定义布局见 {@link registerModulePlugPortLayouts}） */
function portLayoutName(direction: 'top' | 'bottom' | 'left' | 'right') {
  return `modulePlugPort-${direction}`
}

/** 插头沿边滑动时离端点的最小留白（画布单位）：插头本体不滑出框角 */
export const MODULE_PLUG_EDGE_PADDING = 8

function finiteArg(value: unknown): number | null {
  if (value == null || value === '') return null
  const n = Number(value)
  return Number.isFinite(n) ? n : null
}

/**
 * 某端口在当前方向上的锚点（**节点本地坐标**，锚点 = 插头头部）。
 *
 * 端口布局与拖动共用这一处口径：
 * - 默认按同侧均分（与内置 line 布局同规则，保证同侧多桩不重叠）；
 * - `args.x`（上/下边）/ `args.y`（左/右边）存在时以它为准 —— 这是用户手动拖过的
 *   沿线位置（见 viewer 的插头拖动）；
 * - 垂直边只看 x、水平边只看 y：锚点到框边的距离恒为 {@link PLUG_OUTSET}，
 *   节点改宽/改高后插头仍贴着同一条边，不会漂到框内/框外。
 */
export function modulePlugPortAnchor(
  direction: 'top' | 'bottom' | 'left' | 'right',
  bbox: { width: number; height: number },
  index: number,
  count: number,
  args: Record<string, any> = {},
): { x: number; y: number } {
  const ratio = (index + 0.5) / Math.max(count, 1)
  const clampAlong = (value: number, max: number) =>
    Math.min(
      Math.max(value, MODULE_PLUG_EDGE_PADDING),
      Math.max(MODULE_PLUG_EDGE_PADDING, max - MODULE_PLUG_EDGE_PADDING),
    )
  // 只对手动摆过的端口做限位：默认均分位保持原样（同侧端口很多时不会因限位挤堆）
  const manualX = finiteArg(args.x)
  const manualY = finiteArg(args.y)
  if (direction === 'top' || direction === 'bottom') {
    const x = manualX != null ? clampAlong(manualX, bbox.width) : bbox.width * ratio
    return { x, y: direction === 'top' ? -PLUG_OUTSET : bbox.height + PLUG_OUTSET }
  }
  const y = manualY != null ? clampAlong(manualY, bbox.height) : bbox.height * ratio
  return { x: direction === 'left' ? -PLUG_OUTSET : bbox.width + PLUG_OUTSET, y }
}

/**
 * 自定义端口布局：同侧多个端口沿该边均分，再按 {@link modulePlugPortAnchor} 外移 PLUG_OUTSET
 * —— 端点因此落在插头头部，而不是框边；手动拖过的端口按 `args` 定位。
 */
function modulePlugPortLayout(direction: 'top' | 'bottom' | 'left' | 'right') {
  return (ports: Array<Record<string, any>>, bbox: { width: number; height: number }) => {
    const count = Math.max(ports.length, 1)
    return ports.map((args, index) => ({
      position: modulePlugPortAnchor(direction, bbox, index, count, args || {}),
    }))
  }
}

/**
 * 注册四个方向的端口布局（幂等：HMR 重载模块时会再次执行，先摘掉旧的再注册）。
 * 必须在建图前调用一次 —— viewer 在 `new Graph()` 之前调用。
 */
export function registerModulePlugPortLayouts() {
  for (const direction of ['top', 'bottom', 'left', 'right'] as const) {
    const name = portLayoutName(direction)
    Graph.unregisterPortLayout(name)
    Graph.registerPortLayout(name, modulePlugPortLayout(direction))
  }
}

/**
 * 模块框 4 个方向的端口分组（连接桩 = mini 插头）。
 *
 * `position` 用上面的自定义布局（锚点 = 插头头部）；文字布局沿用查看器 PORT_GROUPS 的口径
 * （label 贴端口向一侧让开导线、defLabel 画在框内），数值比锚点在框边时各让开一个
 * PLUG_OUTSET —— 保证文字视觉位置不随锚点外移而漂。
 */
export const MODULE_PLUG_PORT_GROUPS: Record<string, any> = {
  top: {
    position: portLayoutName('top'),
    markup: MODULE_PLUG_PORT_MARKUP,
    attrs: groupAttrs('top', { textAnchor: 'start', x: 5, y: 5 }, { textAnchor: 'middle', y: 27 }),
  },
  bottom: {
    position: portLayoutName('bottom'),
    markup: MODULE_PLUG_PORT_MARKUP,
    attrs: groupAttrs('bottom', { textAnchor: 'start', x: 5, y: -3 }, { textAnchor: 'middle', y: -27 }),
  },
  left: {
    position: portLayoutName('left'),
    markup: MODULE_PLUG_PORT_MARKUP,
    attrs: groupAttrs('left', { textAnchor: 'end', x: 10 }, { textAnchor: 'start', x: 24 }),
  },
  right: {
    position: portLayoutName('right'),
    markup: MODULE_PLUG_PORT_MARKUP,
    attrs: groupAttrs('right', { textAnchor: 'start', x: -10 }, { textAnchor: 'end', x: -24 }),
  },
}
