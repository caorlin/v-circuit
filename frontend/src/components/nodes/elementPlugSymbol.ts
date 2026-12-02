/**
 * 元件插头符号几何 —— 逐条照抄官方符号库 `symbols/electrical-symbols.svg`
 * 的「元件插头」分组（提取自《电器符号.ai》岚图电路图开发标准）。
 *
 * 坐标系：取平移后的实际包围盒 `viewBox 0 0 7.88 13.99`（1 单位 = 1pt）。
 * 源符号位于用户坐标 x∈[858.16, 866.04]、y∈[342.02, 356.01]，
 * 故整体平移 `(-858.16, -342.02)`，path/rect/line 只平移不改形状（不做手工重画）。
 *
 * 结构与「对接插件」同族（terminalSymbol.ts）：顶部圆头外壳内是
 * 中央黑芯（1.15×5.4，0.85 描边）+ 半圆拱 + 底部竖引线（0.8）。
 * 外壳两者**都是白色不透明底**（2026-10-16 起统一；对接插件改前为透明），
 * 差别只在形状：元件插头是带圆头的插头本体（源文件 fill="#fff"、无描边），
 * 对接插件是覆盖整个 viewBox 的矩形底框（同时充当内部图元的定位范围）。
 * 色走 `{{stroke}}` 占位绑定主题 tokens；`class` 仅作样式钩子。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'
import { isRealNodeName } from '@/utils/plugin-code'

export const ELEMENT_PLUG_VIEWBOX = { width: 7.88, height: 13.99 }

/**
 * 元件插头朝向 = **引线指向**（2026-10-16 新增编辑器能力；符号库只有纵向示例：
 * 圆头在上、引线朝下，本方向即 `down` 默认值）：
 * - `down`（默认）/ `up`：竖放（圆头在上、引线朝下 / 图形 180° 翻转）；
 * - `left` / `right`：横放（引线朝左 / 朝右），节点宽高互换（12×21 ↔ 21×12）。
 *
 * 朝向存节点 `data.orientation`；右键「调整朝向」按 {@link ELEMENT_PLUG_ORIENTATION_CYCLE}
 * 顺时针循环切换。viewer 同步做三件事：换宽高（中心不变）、把连接在旧端口的导线迁移到
 * **同语义**新端口（引线端 lead / 圆头端 base）、更新 `data.orientation`（组件自动重绘）。
 */
export type ElementPlugOrientation = 'down' | 'left' | 'up' | 'right'

/** 「调整朝向」循环序列：每步图形**顺时针转 90°**（down → left → up → right → down） */
export const ELEMENT_PLUG_ORIENTATION_CYCLE: readonly ElementPlugOrientation[] = [
  'down',
  'left',
  'up',
  'right',
]

/** 归一化朝向：空值 / 未知脏值一律回落 `down`（老图与异常数据不炸） */
export function elementPlugOrientationOf(data: Record<string, any> = {}): ElementPlugOrientation {
  const raw = String(data?.orientation ?? '')
    .trim()
    .toLowerCase()
  return (ELEMENT_PLUG_ORIENTATION_CYCLE as readonly string[]).includes(raw)
    ? (raw as ElementPlugOrientation)
    : 'down'
}

/**
 * 朝向渲染框：**画布组件与 SVG 导出共用**（画布=导出同源的铁律）。
 *
 * 参数化于符号自身的 viewBox 尺寸（内置 7.88×13.99；`data.symbol` 项目级重绘
 * 允许带自定义 viewBox，`resolveGeometry` 会原样返回其尺寸）——朝向数学对两种几何同时成立。
 *
 * 旋转数学（中心 = (vw/2, vh/2)）：
 * - SVG `rotate` 正角 = 顺时针（屏幕坐标系 y 向下）；引线（原朝下）rotate(90) → 朝左；
 * - 横放时旋转后的包围盒变成 vh×vw，需 `translate(d, -d)`（d = vh/2 − vw/2）
 *   把内容平移回原点，viewBox 随之换为横向。
 * - `up` 绕中心转 180° 包围盒不变，只旋转不平移。
 */
export interface ElementPlugFrame {
  /** SVG viewBox 字符串（竖放 `0 0 vw vh`，横放 `0 0 vh vw`） */
  viewBox: string
  /** viewBox 宽（导出侧按此做 meet 缩放） */
  width: number
  /** viewBox 高（导出侧按此做 meet 缩放） */
  height: number
  /** 内容组 SVG transform（空串 = 恒等） */
  transform: string
  /** 横放（left/right）：节点宽高互换 */
  horizontal: boolean
}

/** 数值格式化：浮点运算产物（如 3.0550000000000006）收敛到 3 位小数、去尾零 */
function fmtNum(x: number): string {
  return String(Number(x.toFixed(3)))
}

export function elementPlugFrame(
  orientation: ElementPlugOrientation,
  viewBoxWidth: number = ELEMENT_PLUG_VIEWBOX.width,
  viewBoxHeight: number = ELEMENT_PLUG_VIEWBOX.height,
): ElementPlugFrame {
  const vw = Number.isFinite(viewBoxWidth) && viewBoxWidth > 0 ? viewBoxWidth : ELEMENT_PLUG_VIEWBOX.width
  const vh =
    Number.isFinite(viewBoxHeight) && viewBoxHeight > 0 ? viewBoxHeight : ELEMENT_PLUG_VIEWBOX.height
  const cx = fmtNum(vw / 2)
  const cy = fmtNum(vh / 2)
  const upright = {
    viewBox: `0 0 ${fmtNum(vw)} ${fmtNum(vh)}`,
    width: vw,
    height: vh,
    horizontal: false,
  }
  const sideways = {
    viewBox: `0 0 ${fmtNum(vh)} ${fmtNum(vw)}`,
    width: vh,
    height: vw,
    horizontal: true,
  }
  switch (orientation) {
    case 'up':
      return { ...upright, transform: `rotate(180 ${cx} ${cy})` }
    case 'left':
      return {
        ...sideways,
        transform: `translate(${fmtNum(vh / 2 - vw / 2)} ${fmtNum(vw / 2 - vh / 2)}) rotate(90 ${cx} ${cy})`,
      }
    case 'right':
      return {
        ...sideways,
        transform: `translate(${fmtNum(vh / 2 - vw / 2)} ${fmtNum(vw / 2 - vh / 2)}) rotate(-90 ${cx} ${cy})`,
      }
    default:
      return { ...upright, transform: '' }
  }
}

/**
 * 朝向 → **导线接入端**与**自由端**所在的端口分组。
 *
 * 接法是照设计图定的（2026-10-16 核对 `YLT1027-手机无线充电系统电路图_复制.svg`）：
 * 13 个元件插头无一例外，**导线都终止在圆头/拱那一端**（拱顶贴着导线端头），
 * 平端只有符号自带的 0.8pt 内部引线（止于边框、不接导线）——与模块框 mini 插头
 * 「紧贴导线的是拱/圆头」同一条口径。所以接入端取圆头所在侧，不是引线侧。
 * viewer 的「调整朝向」用它迁移已连接的边：旧接入端 → 新接入端、旧自由端 → 新自由端。
 */
export const ELEMENT_PLUG_LEAD_GROUP: Record<ElementPlugOrientation, 'top' | 'bottom' | 'left' | 'right'> =
  {
    down: 'top',
    left: 'right',
    up: 'bottom',
    right: 'left',
  }

/** 朝向 → 自由端端口分组（平端 / 内部引线所在侧，与接入端相对，设计图里不接导线） */
export const ELEMENT_PLUG_BASE_GROUP: Record<ElementPlugOrientation, 'top' | 'bottom' | 'left' | 'right'> =
  {
    down: 'bottom',
    left: 'left',
    up: 'top',
    right: 'right',
  }

/** 引线的规范线宽（源文件：竖引线 0.8pt） */
export const ELEMENT_PLUG_LINE_STROKE_WIDTH = '0.8'

/** 拱形与黑芯包边的规范线宽（源文件：0.85pt） */
export const ELEMENT_PLUG_ARCH_STROKE_WIDTH = '0.85'

export const ELEMENT_PLUG_ELEMENTS: SymbolElement[] = [
  // 外壳：白色不透明插头本体（源文件 fill="#fff" fill-rule="evenodd"，无描边）。
  // path 取自源符号 `M866.04,356.01h-7.88v-11.21c0-.93,3.93-2.78,3.95-2.78s3.93,1.84,3.93,2.76v11.23Z`，
  // 起点平移后为 (7.88, 13.99)，其余为相对命令故原样保留。
  {
    tag: 'path',
    attrs: {
      d: 'M7.88 13.99 h-7.88 v-11.21 c0 -.93 3.93 -2.78 3.95 -2.78 s3.93 1.84 3.93 2.76 v11.23 Z',
      fill: '#ffffff',
      'fill-rule': 'evenodd',
      stroke: 'none',
      class: 'plug-shell',
    },
  },
  // 中央黑芯：源文件 `rect x=861.54 y=345.14 w=1.15 h=5.4 stroke="#000" stroke-width=".85"`（无 fill → 默认黑）。
  // 平移 → (3.38, 3.12)；沿 terminalSymbol 的等价画法：芯体填 {{stroke}}（主题线色）+ 0.85 描边，
  // 外框即 1.15+.85 × 5.4+.85 ≈ 2.0×6.25，与对接插件的黑芯同观感。
  {
    tag: 'rect',
    attrs: {
      x: '3.38',
      y: '3.12',
      width: '1.15',
      height: '5.4',
      fill: '{{stroke}}',
      stroke: '{{stroke}}',
      'stroke-width': ELEMENT_PLUG_ARCH_STROKE_WIDTH,
      class: 'plug-core',
    },
  },
  // 半圆拱：源文件 `M865.6,344.92c-.5-1.45-1.87-2.49-3.49-2.49s-2.99,1.04-3.49,2.49`，起点平移后 (7.44, 2.9)。
  {
    tag: 'path',
    attrs: {
      d: 'M7.44 2.9 c-.5 -1.45 -1.87 -2.49 -3.49 -2.49 s-2.99 1.04 -3.49 2.49',
      fill: 'none',
      stroke: '{{stroke}}',
      'stroke-width': ELEMENT_PLUG_ARCH_STROKE_WIDTH,
      'stroke-linecap': 'butt',
      class: 'plug-line',
    },
  },
  // 底部竖引线：源文件 `line x1=862.11 y1=351.58 x2=862.11 y2=356.01`（0.8pt），平移 → x=3.95、y 9.56→13.99。
  {
    tag: 'line',
    attrs: {
      x1: '3.95',
      y1: '9.56',
      x2: '3.95',
      y2: '13.99',
      fill: 'none',
      stroke: '{{stroke}}',
      'stroke-width': ELEMENT_PLUG_LINE_STROKE_WIDTH,
      'stroke-linecap': 'butt',
      class: 'plug-line',
    },
  },
]

export const ELEMENT_PLUG_GEOMETRY: SymbolGeometry = {
  viewBox: ELEMENT_PLUG_VIEWBOX,
  elements: ELEMENT_PLUG_ELEMENTS,
}

/**
 * 元件插头编号标识（画布 `ElementPlugNode.vue` 与导出 `svg-export.ts` 共用）：
 * 符号库示例编号 `CN04-1`，画在符号**右缘起排、向右延伸**。
 * 节点数据名称优先、回退 label；「名称无效」走 {@link isRealNodeName} 统一口径
 * （空 / 就是自动节点 id / 调色板占位 id）→ 返回空串不画文字，避免把自动 id 当编号。
 */
export function elementPlugCodeOf(data: Record<string, any> = {}): string {
  const raw = data.name ?? data.label
  return isRealNodeName(raw, data.id) ? String(raw).trim() : ''
}
