/**
 * 节点形状的 SVG 路径常量与生成器。
 *
 * 画布组件（`components/nodes/*.vue`）与 SVG 导出（`utils/svg-export.ts`）共用同一份，
 * 避免两处绘制不一致。
 */

/**
 * 部分展示主模块（partial_component）的轮廓生成器。
 *
 * 语义：该模块只画出了一部分（还有未展示的针脚），因此右边框不是直线，而是一条
 * 「断裂」S 型波形曲线——上半段向内凹、下半段向外凸，表示图形在此截断延续。
 *
 * 几何来源：设计文件 `未标题-3_复制.svg`（Illustrator 29.0.0 导出，纯 pt 坐标）：
 * `d="M462.92,332.58 h-90.67 v-70.87 h90.67 s-7.22,18.95 0,35.43 c7.22,16.49 0,35.43 0,35.43 Z"`
 * —— 直边部分 90.67×70.87pt，波形两段各 35.43pt（= 半高），控制点横向偏移 7.22pt、
 * 纵向 18.95pt（上段）与 16.49pt（下段）。文件高 70.87pt = 25mm → 画布 100 单位，
 * 系数 100/70.87 = 1.411，据此换算出下表的绝对值。
 *
 * **为什么是生成器而不是一条固定路径**：符号原先画在 `140×60` 的 viewBox 里靠
 * `preserveAspectRatio="none"` 拉伸，节点一旦改成 100 高就被纵向拉长 1.667 倍（外形不再
 * 等于文件），而且拖宽时撕裂边的幅度也按宽度比例被横向拽长。现在按节点实际尺寸出路径：
 * 幅度 `TORN_AMPLITUDE` 是**绝对单位**、只随高度分段，直边贴满节点，所以
 * 「放大缩小只改长度、右侧弧度不变形」。
 */

/** 撕裂边控制点的横向偏移（文件 7.22pt × 1.411），决定弧的肥瘦 */
const TORN_AMPLITUDE = 10.19

/** 三次贝塞尔相对基线的最大外凸量 = 4/9 × 控制点偏移，用于把波形收进节点边框内 */
const TORN_BULGE = (TORN_AMPLITUDE * 4) / 9

/** 上/下两段控制点的纵向位置占半高的比例（取自文件：18.95/35.43、16.49/35.43） */
const TORN_UPPER_CONTROL = 0.5349
const TORN_LOWER_CONTROL = 0.4654

/** 内框留白：让 1px 描边不被节点边界裁掉 */
const INSET = 1

/**
 * 按节点尺寸生成「右侧撕裂」模块框轮廓。
 *
 * 波形基线内缩 `TORN_BULGE`，使下半段的外凸峰值正好落在 `w - INSET` 上、
 * 上半段的内凹与外凸都不越出节点边框（`.incomplete-node` 是 overflow:hidden）。
 */
export function incompleteModulePath(w: number, h: number): string {
  const x0 = INSET
  const y0 = INSET
  // 尺寸异常（拖到极小）时兜底，避免基线越过左边导致路径反向
  const x1 = Math.max(x0 + 1, w - INSET - TORN_BULGE)
  const y1 = Math.max(y0 + 1, h - INSET)
  const yc = (y0 + y1) / 2
  const hh = (y1 - y0) / 2
  return (
    `M ${x0} ${y0} ` +
    `L ${round(x1)} ${y0} ` +
    `C ${round(x1)} ${y0} ${round(x1 - TORN_AMPLITUDE)} ${round(y0 + hh * TORN_UPPER_CONTROL)} ${round(x1)} ${round(yc)} ` +
    `C ${round(x1 + TORN_AMPLITUDE)} ${round(yc + hh * TORN_LOWER_CONTROL)} ${round(x1)} ${y1} ${round(x1)} ${y1} ` +
    `L ${x0} ${y1} Z`
  )
}

function round(value: number): number {
  return Math.round(value * 100) / 100
}
