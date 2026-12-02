/**
 * 继电器符号几何 —— 逐条照抄官方符号库 `symbols/electrical-symbols.svg`
 * 的 `sym-relay`（提取自《电器符号.ai》岚图电路图开发标准）。
 *
 * 坐标系 `viewBox 0 0 158.08 55.93`（1 单位 = 1pt），节点默认尺寸 221.66×77.52
 * （55.415×19.38mm × 4 单位/mm，《节点高度和宽度》文件）。
 * 85/86 线圈 + 30/87/87a 触点，虚线表示机械联动；87a 引线不接外框（规范特征）。
 *
 * 器件名**两处并存**（不是二选一）：
 *   ① 符号本体自带的通用名「继电器」—— 符号库里它是**符号本体的一部分**
 *      （`<text translate(683.93 106.13) font-size=8>继电器</text>`），画在框内右侧、垂直居中，
 *      因此留在几何 `RELAY_ELEMENTS` 里随几何一起渲染（见文件末尾的 text 图元）；
 *   ② 节点实例的编号/名称（如 `ER14`）—— 由 `relayInstanceName` 从节点数据取（仅名称有效时返回），
 *      画在框**右上角、居左对齐**（标准 1.11），由画布/导出各自绘制，避免写死进几何。
 *      名称无效时右上角**不画**（框内已有通用名，再兜底会重复）。
 *
 * 画布组件 `RelayNode.vue` 与 SVG 导出 `utils/svg-export.ts` 共用同一份
 * `RELAY_ELEMENTS`，避免两处绘制漂移。
 *
 * **可主题化槽位**（标准配置页「继电器」条目改的就是这四项）：
 *   `{{fill}}` 外壳底色 · `{{stroke}}` **内部**线条 · `{{sw}}` 外框线宽 · `{{fc}}` 文字色
 * 内部引线维持 0.5/0.75pt 的规范细线，不参与 `sw`；触点白色圆盖是结构图元
 * （盖住引线端头形成空心观感），也不随主题变色。
 * 源文件外框是 #231815、内部线条 #040000 —— 这是符号表给的两个独立规范色，
 * 因此**最外层外壳**用独立常量 {@link RELAY_SHELL_STROKE}（#231815，不随主题「线条色」变），
 * 内部件继续走 `{{stroke}}`（默认 {@link RELAY_STROKE} = #040000）。
 */
import type { SymbolElement, SymbolGeometry } from './symbolElement'
import { isRealNodeName } from '@/utils/plugin-code'
import { fitText } from '@/utils/text-fit'

export const RELAY_VIEWBOX = { width: 158.08, height: 55.93 }

/** 外壳默认底色（规范灰 #dbdddd，与电源框同族）→ 样式面板的「填充色」 */
export const RELAY_BOX_FILL = '#dbdddd'

/** 默认线条墨色（内部件）→ 样式面板的「线条/边框色」 */
export const RELAY_STROKE = '#040000'

/**
 * 最外层外壳的描边色（符号表权威值 #231815）。
 * 符号表里外壳与内部件是两个独立规范色，故外壳单独取值、不随主题「线条色」变；
 * 内部件继续用 {@link RELAY_STROKE}（经 `{{stroke}}` 绑定主题）。
 */
export const RELAY_SHELL_STROKE = '#231815'

/** 默认文字色（引脚号与器件名同色）→ 样式面板的「文字颜色」 */
export const RELAY_TEXT_COLOR = '#000000'

/** 默认外框线宽（pt）→ 样式面板的「描边宽度」 */
export const RELAY_SHELL_STROKE_WIDTH = 1

/** 器件名（编号/名称缺失时的兜底显示值；也是符号本体自带的通用器件名） */
export const RELAY_SYMBOL_LABEL = '继电器'

/** 器件名字体族（同符号库：SimHei 主字体，回退常见中文黑体） */
const NAME_FONT_FAMILY = 'SimHei, "Microsoft YaHei", "Noto Sans CJK SC", sans-serif'

/** 引脚号等拉丁文字的字体族（同符号库） */
const PIN_FONT = 'Arial, Helvetica, sans-serif'

/** 引线条：0.5pt 实线，只描边不填充 */
function lead(d: string): SymbolElement {
  return {
    tag: 'path',
    attrs: { d, fill: 'none', stroke: '{{stroke}}', 'stroke-width': '0.5' },
  }
}

/** 空心触点：白色圆盖住引线端头，形成空心观感（盖色固定，不随主题） */
function contact(cx: number, cy: number): SymbolElement {
  return {
    tag: 'circle',
    attrs: {
      cx: String(cx),
      cy: String(cy),
      r: '1.04',
      fill: '#ffffff',
      stroke: '{{stroke}}',
      'stroke-width': '0.5',
    },
  }
}

/** 引脚编号文字 */
function pinLabel(text: string, x: number, y: number): SymbolElement {
  return {
    tag: 'text',
    attrs: {
      x: String(x),
      y: String(y),
      'font-size': '6.14',
      'font-family': PIN_FONT,
      fill: '{{fc}}',
    },
    text,
  }
}

/** sym-relay 全量图元，绘制顺序与官方符号库一致 */
export const RELAY_ELEMENTS: SymbolElement[] = [
  // 外壳：底色 + 描边（描边中线即外框，85/30 与 86/87 引线落在线上交点上）
  // 说明：外壳描边用独立常量 RELAY_SHELL_STROKE（#231815，符号表权威值），
  // 与内部件（{{stroke}}，默认 #040000）区分开 —— 两者是符号表里的两个独立规范色。
  {
    tag: 'rect',
    attrs: {
      x: '0.5',
      y: '0.5',
      width: '157.08',
      height: '54.93',
      fill: '{{fill}}',
      stroke: RELAY_SHELL_STROKE,
      'stroke-width': '{{sw}}',
    },
  },
  // 内框：线圈与开关机构的包围盒（0.75pt）
  {
    tag: 'rect',
    attrs: {
      x: '28.59',
      y: '11.18',
      width: '79',
      height: '33.57',
      fill: 'none',
      stroke: '{{stroke}}',
      'stroke-width': '0.75',
    },
  },
  // 活动臂：30 触点圆心斜向下接至 87a 触点
  lead('M95.96 34.55 L91.19 23.38'),
  // 30 引线：自触点向上接外框上边
  lead('M91.17 22 L91.17 0.5'),
  // 机械联动虚线：线圈 → 开关机构
  {
    tag: 'path',
    attrs: {
      d: 'M41.94 28.31 L84.63 28.31',
      fill: 'none',
      stroke: '{{stroke}}',
      'stroke-width': '0.5',
      'stroke-dasharray': '3.31 1.985',
    },
  },
  // 30 空心触点（活动臂枢轴）
  contact(91.17, 22.53),
  // 87 引线：触点向下接外框下边
  lead('M81.17 34.12 L81.17 48.39 L81.17 55.44'),
  // 85 引线：线圈顶端向上接外框上边
  lead('M37.3 20.37 L37.3 0.5'),
  // 86 引线：线圈底端向下接外框下边
  lead('M37.19 39.01 L37.19 55.44'),
  // 线圈：三段向右鼓出的空心弧线（85 —— 86）
  lead('M37.24 20.29 C39.5 20.29 41.34 22.12 41.34 24.38 C41.34 26.64 39.5 28.48 37.24 28.48 C36.02 28.48 34.91 27.94 34.16 27.08'),
  lead('M34.17 27.08 C34.92 26.23 36.02 25.69 37.24 25.69 C39.5 25.69 41.34 27.52 41.34 29.78 C41.34 32.04 39.5 33.88 37.24 33.88 C36.02 33.88 34.92 33.34 34.17 32.49'),
  lead('M34.17 32.21 C34.92 31.36 36.02 30.82 37.24 30.82 C39.5 30.82 41.34 32.65 41.34 34.92 C41.34 37.18 39.5 39.01 37.24 39.01'),
  // 87a 引线：触点向下、**不接外框**（止于 y=51.29，留约 4pt 缺口，规范特征）
  lead('M97.34 34.12 L97.34 45.61 L97.34 51.29'),
  // 87a / 87 空心触点
  contact(97.34, 33.71),
  contact(81.17, 33.88),
  // 引脚编号
  pinLabel('85', 38.89, 7.55),
  pinLabel('30', 93.89, 7.55),
  pinLabel('86', 40.59, 51.65),
  pinLabel('87', 84.19, 51.65),
  pinLabel('87a', 99.09, 51.25),
  // 器件名（符号本体自带的通用名「继电器」）：框内右侧、垂直居中。
  // 源自符号库 `translate(683.93 106.13) font-size=8 fill=#231815 继电器`，
  // 相对外壳原点 (568.51, 76.85) 换算 ≈(115.42, 29.28)，与本项目改动前的硬编码 (115.89, 29.05) 一致
  // （沿用旧值，保持与历史观感逐像素对齐）。fill 走 {{fc}} 占位 → 主题「文字颜色」。
  {
    tag: 'text',
    attrs: {
      x: '115.89',
      y: '29.05',
      'font-size': '8',
      'font-family': NAME_FONT_FAMILY,
      fill: '{{fc}}',
    },
    text: RELAY_SYMBOL_LABEL,
  },
]

/** 继电器整份几何（含 viewBox），重绘与渲染的内置兜底 */
export const RELAY_GEOMETRY: SymbolGeometry = { viewBox: RELAY_VIEWBOX, elements: RELAY_ELEMENTS }

/**
 * 继电器**实例**编号/名称（不含兜底）—— 画布 `RelayNode.vue` 与导出 `svg-export.ts` 的
 * **右上角**文本共用，保证两侧一致。
 *
 * <p>由节点数据驱动（标准 1.11：继电器编号及名称位于继电器框右上角、居左对齐）：
 * `data.name` 优先，回退 `data.label`。**名称无效时返回空串**（调用方据此不画右上角）——
 * 因为符号本体自带的通用名「继电器」已由几何 `RELAY_ELEMENTS` 画在框内右侧
 * （见本文件末尾的 text 图元），若右上角再画一遍同名兜底就会重复。
 *
 * <p>「名称无效」走 {@link isRealNodeName} 统一口径：名称为空 / 名称就是自动节点 id
 * （加载链路在无名称时会把 id 兜底写进 name）/ 调色板占位 id —— 都返回空串。
 *
 * <p>需要「无名称时也要有可读文案」的场景请用 {@link relayDisplayName}（带兜底）。
 */
export function relayInstanceName(data: Record<string, any> = {}): string {
  const raw = data.name ?? data.label
  return isRealNodeName(raw, data.id) ? String(raw).trim() : ''
}

/**
 * 继电器显示名（**带兜底**）—— 名称无效时回落符号库通用名 `RELAY_SYMBOL_LABEL`（“继电器”）。
 *
 * <p>与 {@link relayInstanceName} 的关系：`relayDisplayName = relayInstanceName || RELAY_SYMBOL_LABEL`。
 * 保留本函数给「必须有文案」的场景（如无名称也需要一个可读名称的消费方）；
 * **右上角实例文本不要用它** —— 符号本体已在框内画了通用名，右上角再画会重复。
 */
export function relayDisplayName(data: Record<string, any> = {}): string {
  return relayInstanceName(data) || RELAY_SYMBOL_LABEL
}

/** 右上角实例名的字号（画布 HTML 与导出 SVG 共用，保证两侧同字号） */
export const RELAY_NAME_FONT_SIZE = 8

/** 名称右缘内边距（px）：与画布 `.relay-name { right: 4px }`、导出 `w - 4` 一致 */
const RELAY_NAME_RIGHT_PAD = 4

/** 名称左缘与框内引脚号之间的最小间隙（px） */
const RELAY_NAME_PIN_GAP = 4

/**
 * 引脚号 '30' 文字右缘在节点宽上的比例。
 * 30 的引线落在节点宽 57.67% 处（viewBox x=93.89 / 158.08），其 '30' 两字符
 * （几何 fontSize 6.14、按 0.62 估算 ≈ 7.6pt）再向右 → ≈ 101.5 / 158.08。
 * 名称左缘必须落在该比例右侧，才不会压到框内引脚号。
 */
const RELAY_PIN30_RIGHT_RATIO = 0.6421

/**
 * 继电器右上角实例名的**最大像素宽**（保证不压框内引脚号）。
 * 右缘留 {@link RELAY_NAME_RIGHT_PAD}，左缘让出引脚号区（{@link RELAY_PIN30_RIGHT_RATIO}）再留 4px 间隙。
 * 画布与导出**共用同一取值**，因此同一长名两侧截断到同一可见文字。
 * nodeWidth ≤ 0（无尺寸信息，如调色板预览）时返回 Infinity = 不截断。
 */
export function relayNameMaxWidth(nodeWidth: number): number {
  if (!(nodeWidth > 0)) return Number.POSITIVE_INFINITY
  return Math.max(
    16,
    nodeWidth * (1 - RELAY_PIN30_RIGHT_RATIO) - RELAY_NAME_RIGHT_PAD - RELAY_NAME_PIN_GAP,
  )
}

/**
 * 右上角实例名的**最终可见文字**（画布 `RelayNode.vue` 与导出 `svg-export.ts` 共用，口径只此一份）：
 * 名称有效（{@link relayInstanceName}）→ 名称、否则空串（不画）；再按 {@link relayNameMaxWidth} 用
 * {@link fitText} 截断。两侧调它 → 同一长名可见文字一致、且都不压引脚号。
 */
export function relayInstanceText(data: Record<string, any> = {}, nodeWidth = 0): string {
  return fitText(relayInstanceName(data), RELAY_NAME_FONT_SIZE, relayNameMaxWidth(nodeWidth))
}
