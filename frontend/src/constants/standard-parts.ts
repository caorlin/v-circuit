/**
 * 标准配件目录（模型驱动调色板）：把「有哪些节点、多大、什么颜色、生成什么连接桩、
 * 支持哪些能力」全部建模成数据，界面（右侧调色板 / 右键菜单）只是这份模型的视图。
 *
 * 后端目录接口接上后，只需在 load() 里把下发数据 merge 进 `STANDARD_PARTS`，
 * 调色板、放置逻辑、能力菜单一行都不用改。
 *
 * 预览用**真组件**（与画布同一个 Vue 节点组件 + mock node），所见即所画；
 * 绞接点是原生 X6 circle、没有 Vue 组件，模型里以 `nativeShape` 标记，预览画色点。
 */
import type { Component } from 'vue'
import type { Node } from '@antv/x6'
import ComponentNode from '@/components/nodes/ComponentNode.vue'
import IncompleteComponentNode from '@/components/nodes/IncompleteComponentNode.vue'
import GroundNode from '@/components/nodes/GroundNode.vue'
import TerminalNode from '@/components/nodes/TerminalNode.vue'
import TwistedPairNode from '@/components/nodes/TwistedPairNode.vue'
import FuseBoxNode from '@/components/nodes/FuseBoxNode.vue'
import FuseNode from '@/components/nodes/FuseNode.vue'
import RelayNode from '@/components/nodes/RelayNode.vue'
import ElementPlugNode from '@/components/nodes/ElementPlugNode.vue'
import JumpCanNode from '@/components/nodes/JumpCanNode.vue'
import JumpLinNode from '@/components/nodes/JumpLinNode.vue'
import { INCOMPLETE_SHAPE } from '@/components/nodes/register'
import type { SymbolGeometry } from '@/components/nodes/symbolElement'

export const COMPONENT_SHAPE = 'circuit-component'
export const SPLICE_DOT_SHAPE = 'circle'

/** 新增节点的连接桩生成策略（原 buildPalettePorts 里的 shape 分支判断，收进模型） */
export type PartPortStrategy =
  /** 上/下两个连接桩（默认） */
  | 'top-bottom'
  /** 有且只有一个上方连接桩，桩上不出文字（接地） */
  | 'single-top'
  /** 连接桩位置由符号固定：引脚引线 × 外框交点（继电器） */
  | 'symbol-fixed'
  /** 不生成连接桩（双绞线标记、绞接点） */
  | 'none'

/** 能力边界：右键菜单项等交互入口全部由模型推导，不在视图里硬编码 shape */
export interface PartCapabilities {
  /** 右键「转换为 …」的目标 shape（仅完整/非完整模块这对互转节点声明） */
  convertsTo?: string
  /** 转换菜单文案 */
  convertLabel?: string
  /**
   * 支持右键「调整朝向」（2026-10-16）：元件插头按顺时针循环切换引线方向
   * （down → left → up → right → down），viewer 的 rotateElementPlug 同步迁移
   * 尺寸（竖横互换，中心不变）、端口（引线端 lead / 圆头端 base）与已连接的边。
   */
  rotatable?: boolean
}

/** 调色板预览：直接挂画布同款节点组件，mock node 提供 shape / data */
export interface PartPreview {
  component: Component
  /** 渲染真组件所需的 props（node 为 mock、label 等按各组件的 props 口径） */
  props: Record<string, any>
}

export interface StandardPart {
  /** 目录唯一 id（后端接上后与目录接口主键对齐） */
  id: string
  shape: string
  label: string
  /** 调色板分组名 */
  category: string
  width: number
  height: number
  /** 品牌色：调色板色点 / 幽灵 / 底色 */
  color: string
  portStrategy: PartPortStrategy
  /** 连接桩上是否展示端口 id 文本（对接插件的 pinNo 画在本体内部，桩上不出字） */
  showPortLabel: boolean
  /**
   * 连接桩圆点是否可见。缺省（`undefined`）= 可见（上下左右画淡蓝小圆环）。
   *
   * 置 `false`（对接插件）：**不画圆点但保留全部连接能力** —— 圆盘的命中区域照常
   * hover / 吸附 / 拖线（只把 stroke 变 none，fill 仍为 transparent），
   * 让导线看起来「直接连在插件本体上」。与查看器侧的
   * `CircuitDiagramViewer.TERMINAL_PORT_GROUPS` 是同一口径，两处必须同步。
   */
  showPortCircle?: boolean
  /**
   * 连接桩渲染为 **mini 元件插头**（2026-10-16）：模块框（主模块 / 非完整模块）的连接桩
   * 不再画淡蓝圆环，而是画一个小尺寸元件插头——引线端朝外迎着导线、圆头端朝模块框
   * （上边桩引线朝上、下边桩引线朝下翻转……与端口所在边一致）。
   * 与查看器 `MODULE_PLUG_PORT_GROUPS`（`nodes/modulePlugPorts.ts`）同一数据源，两入口必须同步。
   */
  plugPorts?: boolean
  /**
   * 调色板条目文案（`label`）是否**不是**该形状的业务名称。
   *
   * 置 `true` 表示：本形状的画布文字由**业务编号/名称**驱动（保险丝 / 对接插件 / 元件插头 /
   * 继电器 / 接地 / 绞接点），而 `label` 只是调色板条目文案（「对接插件」「5A」「继电器」…）。
   * `placePaletteNode` 见到此标记就**不把 `label` 写进 `data.name`/`data.label`**（留空）——
   * 否则新增时会把条目文案当成编号画到画布上（如对接插件显示「对接插件」、继电器右上角
   * 多画一个「继电器」）。条目文案另存 `data.paletteLabel` 备查。
   *
   * 未置位（默认 `false`）= `label` 就是合理的默认显示文案（主模块 / 非完整主模块 /
   * 保险丝盒 / 双绞线 / 至CAN·至LIN 转接符），放置时照旧写进 `data.name`/`data.label`。
   */
  paletteLabelIsNotName?: boolean
  /** 原生 X6 形状（非 Vue 组件）：放置时直接透传给 addNode 的 attrs */
  nativeAttrs?: Record<string, any>
  /** 项目样式下发的重绘几何（节点组件/导出经 resolveGeometry 净化后优先于内置）；放置时写入 data.symbol */
  symbol?: SymbolGeometry | string
  preview?: PartPreview
  capabilities: PartCapabilities
  /** false = 不进调色板（非完整节点只能通过右键转换得到） */
  inPalette: boolean
}

/** 构造预览用的 mock node：节点组件只读 `shape` 与 `getData()` */
function mockNode(shape: string, data: Record<string, any> = {}): Node {
  return { shape, getData: () => data } as unknown as Node
}

/** 各额定电流保险丝（颜色与《电器符号.ai》符号库实测一致，尺寸 20×32 = 14.17×22.68pt 等比） */
const FUSE_PARTS: StandardPart[] = [
  { rating: '5A', shape: 'fuse_5a', color: '#c54f1d' },
  { rating: '7.5A', shape: 'fuse_7_5a', color: '#62431e' },
  { rating: '10A', shape: 'fuse_10a', color: '#e6221d' },
  { rating: '15A', shape: 'fuse_15a', color: '#1c489d' },
  { rating: '20A', shape: 'fuse_20a', color: '#efea3a' },
  { rating: '25A', shape: 'fuse_25a', color: '#ecbe77' },
  { rating: '30A', shape: 'fuse_30a', color: '#2a893b' },
  { rating: '40A', shape: 'fuse_40a', color: '#dd4212' },
  { rating: '其他大容量', shape: 'fuse_large', color: '#9e9a99' },
].map((f) => ({
  id: f.shape,
  shape: f.shape,
  label: f.rating,
  category: '保险丝',
  width: 20,
  height: 32,
  color: f.color,
  portStrategy: 'top-bottom' as const,
  showPortLabel: true,
  // 保险丝调色板 label 是额定电流（如 '10A'），不是编号 → 放置时不写进 name/label
  paletteLabelIsNotName: true,
  preview: { component: FuseNode, props: { node: mockNode(f.shape) } },
  capabilities: {},
  inPalette: true,
}))

export const STANDARD_PARTS: StandardPart[] = [
  {
    id: COMPONENT_SHAPE,
    shape: COMPONENT_SHAPE,
    label: '主模块',
    category: '常用',
    width: 140,
    height: 100,
    color: '#6366f1',
    portStrategy: 'top-bottom',
    showPortLabel: true,
    // 连接桩 = mini 元件插头（modulePlugPorts.ts，与查看器载入侧强制覆盖同源）
    plugPorts: true,
    preview: {
      component: ComponentNode,
      props: { node: mockNode(COMPONENT_SHAPE, { label: '主模块' }) },
    },
    capabilities: {
      convertsTo: INCOMPLETE_SHAPE,
      convertLabel: '转换为非完整节点',
    },
    inPalette: true,
  },
  {
    id: INCOMPLETE_SHAPE,
    shape: INCOMPLETE_SHAPE,
    label: '非完整主模块',
    category: '常用',
    width: 140,
    height: 100,
    color: '#6366f1',
    portStrategy: 'top-bottom',
    showPortLabel: true,
    // 连接桩 = mini 元件插头（modulePlugPorts.ts，与查看器载入侧强制覆盖同源）
    plugPorts: true,
    preview: {
      component: IncompleteComponentNode,
      props: { node: mockNode(INCOMPLETE_SHAPE, { label: '非完整主模块' }) },
    },
    capabilities: {
      convertsTo: COMPONENT_SHAPE,
      convertLabel: '转换为完整节点',
    },
    // 只能通过右键转换得到，不占调色板位置
    inPalette: false,
  },
  {
    id: 'circuit-ground',
    shape: 'circuit-ground',
    label: '接地',
    category: '常用',
    // 4.869×1.517mm × 4 单位/mm（《节点高度和宽度》文件）
    width: 19.476,
    height: 6.068,
    color: '#12b76a',
    portStrategy: 'single-top',
    showPortLabel: false,
    // 搭铁的画布文字是编号（如 G12），「接地」只是条目文案 → 放置时不写进 name/label
    paletteLabelIsNotName: true,
    preview: { component: GroundNode, props: { data: { name: 'GND' } } },
    capabilities: {},
    inPalette: true,
  },
  {
    id: SPLICE_DOT_SHAPE,
    shape: SPLICE_DOT_SHAPE,
    label: '绞接点',
    category: '常用',
    // 2×2mm × 4 单位/mm（《节点高度和宽度》文件）
    width: 8,
    height: 8,
    color: '#231815',
    portStrategy: 'none',
    showPortLabel: false,
    // 绞接点的画布文字是编号（如 SP_RYSB07），「绞接点」只是条目文案 → 放置时不写进 name/label
    paletteLabelIsNotName: true,
    // 原生实心圆（官方符号库 sym-splice-dot 色 #231815），圆点旁不写名称
    nativeAttrs: {
      circle: { fill: '#231815', stroke: '#231815' },
      label: { text: '' },
    },
    capabilities: {},
    inPalette: true,
  },
  {
    id: 'circuit-terminal',
    shape: 'circuit-terminal',
    label: '对接插件',
    category: '常用',
    // 2.78×6.978mm × 4 单位/mm（《节点高度和宽度》文件）
    width: 11.12,
    height: 27.912,
    color: '#4f46e5',
    portStrategy: 'top-bottom',
    // pinNo 绘制在插件本体内部，桩上不出端口 id 文本
    showPortLabel: false,
    // 连接桩圆点不显示（2026-10-16）：线直接连在插件本体上，连接/改接能力不受影响
    showPortCircle: false,
    // 对接插件的画布文字是插件对编号，条目文案「对接插件」不是名称 → 放置时不写进 name/label
    paletteLabelIsNotName: true,
    preview: { component: TerminalNode, props: { node: mockNode('circuit-terminal') } },
    capabilities: {},
    inPalette: true,
  },
  {
    // 元件插头：与对接插件同族的插入本体（几何 elementPlugSymbol.ts）。
    // 尺寸换算：项目里对接插件节点宽 12（外壳同为 7.88pt 宽），故元件插头同样取宽 12；
    // 高按 viewBox 等比 12 × 13.99/7.88 ≈ 21.3 → 21（画布刻意放大符号，见 report「尺寸基准」）。
    id: 'circuit-element-plug',
    shape: 'circuit-element-plug',
    label: '元件插头',
    category: '常用',
    width: 12,
    height: 21,
    color: '#2563eb',
    portStrategy: 'top-bottom',
    // 编号标识画在本体右侧，桩上不出端口 id 文本（与对接插件同理）
    showPortLabel: false,
    // 元件插头的画布文字是编号（如 CN04-1），条目文案「元件插头」不是名称 → 放置时不写
    paletteLabelIsNotName: true,
    preview: {
      component: ElementPlugNode,
      // 预览只画符号图形：不喂编号（放置态口径一致），hideLabel 关掉右侧编号，避免溢出 36px 图标框
      props: { node: mockNode('circuit-element-plug'), hideLabel: true },
    },
    // 支持右键「调整朝向」：引线方向四向循环（尺寸/端口/连线随迁，见 viewer.rotateElementPlug）
    capabilities: { rotatable: true },
    inPalette: true,
  },
  {
    // 至CAN系统原理图转接符（几何 jumpCanSymbol.ts）：viewBox 68.03×8.5。
    // 尺寸换算：与对接插件同一 pt→单位比例 ≈1.5（12/7.88）→ 68.03×1.5≈102、8.5×1.5≈12.75→13。
    id: 'circuit-jump-can',
    shape: 'circuit-jump-can',
    label: '至CAN系统原理图',
    category: '常用',
    width: 102,
    height: 13,
    color: '#d97706',
    portStrategy: 'top-bottom',
    showPortLabel: false,
    // 预览只画符号图形：hideLabel 关掉右侧说明文字（条目文案已表达含义，且避免溢出图标框）
    preview: { component: JumpCanNode, props: { node: mockNode('circuit-jump-can'), hideLabel: true } },
    capabilities: {},
    inPalette: true,
  },
  {
    // 至LIN系统原理图转接符（几何 jumpLinSymbol.ts）：viewBox 15.52×8.7。
    // 尺寸换算：同 k≈1.5 → 15.52×1.5≈23.3→23、8.7×1.5≈13.05→13。
    id: 'circuit-jump-lin',
    shape: 'circuit-jump-lin',
    label: '至LIN系统原理图',
    category: '常用',
    width: 23,
    height: 13,
    color: '#7c3aed',
    portStrategy: 'top-bottom',
    showPortLabel: false,
    preview: { component: JumpLinNode, props: { node: mockNode('circuit-jump-lin'), hideLabel: true } },
    capabilities: {},
    inPalette: true,
  },
  {
    id: 'circuit-twisted',
    shape: 'circuit-twisted',
    label: '双绞线',
    category: '常用',
    width: 120,
    height: 28,
    color: '#0d9488',
    portStrategy: 'none',
    showPortLabel: false,
    preview: { component: TwistedPairNode, props: {} },
    capabilities: {},
    inPalette: true,
  },
  {
    id: 'fuse_box',
    shape: 'fuse_box',
    label: '保险丝盒',
    category: '保险丝',
    width: 200,
    height: 104,
    color: '#9ca3af',
    portStrategy: 'top-bottom',
    // 连接桩 = mini 元件插头（与 circuit-component 完全一致，见 modulePlugPorts.ts）
    plugPorts: true,
    showPortLabel: true,
    preview: {
      component: FuseBoxNode,
      props: { node: mockNode('fuse_box'), label: '保险丝盒' },
    },
    capabilities: {},
    inPalette: true,
  },
  ...FUSE_PARTS,
  {
    id: 'circuit-relay',
    shape: 'circuit-relay',
    label: '继电器',
    category: '继电器',
    // 55.415×19.38mm × 4 单位/mm（《节点高度和宽度》文件）
    width: 221.66,
    height: 77.52,
    color: '#1f1f1f',
    portStrategy: 'symbol-fixed',
    showPortLabel: true,
    // 继电器的画布文字是编号/名称（如 ER14），条目文案「继电器」不是名称 → 放置时不写
    // （否则右上角会多画一个「继电器」，与本体内置通用名重复）
    paletteLabelIsNotName: true,
    preview: { component: RelayNode, props: { node: mockNode('circuit-relay') } },
    capabilities: {},
    inPalette: true,
  },
]

/** 调色板分组（模型派生视图：只含 inPalette 项，按 category 首次出现顺序分组） */
export const PALETTE_PART_GROUPS: { category: string; items: StandardPart[] }[] = (() => {
  const groups: { category: string; items: StandardPart[] }[] = []
  for (const part of STANDARD_PARTS) {
    if (!part.inPalette) continue
    let group = groups.find((g) => g.category === part.category)
    if (!group) {
      group = { category: part.category, items: [] }
      groups.push(group)
    }
    group.items.push(part)
  }
  return groups
})()

const PART_INDEX = new Map(STANDARD_PARTS.map((p) => [p.shape, p]))

/** 按 shape 查目录项（放置、右键能力菜单都用它，视图不再各自硬编码 shape 串） */
export function findStandardPart(shape: string): StandardPart | undefined {
  return PART_INDEX.get(shape)
}

/**
 * 调色板条目 → 放置节点 `data` 的**唯一口径**（`placePaletteNode` 与语义核查共用，避免两处各写一份）。
 *
 * <p>关键约定：`part.label` 是**条目文案**（「对接插件」「5A」…），不是业务名称。
 * 对「画布文字由业务编号/名称驱动」的形状（`paletteLabelIsNotName=true`：保险丝 / 对接插件 /
 * 元件插头 / 继电器 / 接地 / 绞接点），**不把 `label` 写进 `name`/`label`**（留空）——
 * 否则新增时会被组件当成编号画到画布上；条目文案另存 `data.paletteLabel` 备查。
 * 其余形状（主模块 / 非完整主模块 / 保险丝盒 / 双绞线 / 转接符）的 `label` 就是合理默认显示文案，照旧写入。
 *
 * @param part   目录条目
 * @param nodeId 新节点 id（`<shape>-<时间戳>`，与顶层 id 保持一致）
 */
export function paletteNodeData(part: StandardPart, nodeId: string): Record<string, any> {
  return {
    ...(part.paletteLabelIsNotName
      ? { label: '', name: '', paletteLabel: part.label }
      : { label: part.label, name: part.label }),
    id: nodeId,
    componentNumber: '',
    pinNumber: '',
    // 标准重绘几何随节点数据下发（画布组件与 SVG 导出经 resolveGeometry 消费）
    ...(part.symbol ? { symbol: part.symbol } : {}),
  }
}
