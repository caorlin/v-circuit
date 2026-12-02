/**
 * 参考样图（Illustrator 导出的汽车电路图）导线结构还原。
 *
 * 与 svg-export.ts 的 serializeGraphSvg 配合：克隆画布、内联样式之后调用
 * applyReferenceWireStructure，把生成结果的导线结构对齐到参考样图口径：
 * 1. 双线叠加 —— 每根彩色粗线补一条同路径的黑色细芯线（样图里 st17/st14/st15 等
 *    3px 彩线全部与 st6/st12 的 0.8px 黑线成对出现）；
 * 2. 线色标签白底 —— 白底矩形 + 黑色文字（样图 st55 rect 40.68×10.2 + st7 黑字），
 *    替代画布上的灰字 + 白描边（白描边在导出后会被 stripTextHalo 清掉，剩灰字压线看不清）；
 * 3. 标签置顶 —— 把标签从各自边里搬到 stage 末尾的独立图层，否则后画的导线会盖住白底
 *    （X6 每个图元一层，标签只在自己那条边之上）。
 *
 * 本文件刻意不 import 任何模块（无 @/ 别名、无 @antv/x6），可被 node 脚本直接加载
 * 做离线验证（与 svg-text-halo.ts 同一模式）。
 *
 * @author zyj
 * @date 2026/10/14
 */

/** 黑芯线只加在线宽不低于该值的导线上：细线（双色内层 / 绞接点串联线 ≈1.13 单位）不加，避免糊成一团 */
const CORE_MIN_WIDTH = 2

/**
 * 黑芯线宽：参考样图黑线 0.8pt。本文件不 import 任何模块（可被 node 直接加载做离线验证），
 * 故按「画布 1 单位 = 0.25mm」就地换算：0.8pt × (25.4/72) × 4 ≈ 1.129 单位。
 */
const CORE_STROKE_WIDTH = 0.8 * (25.4 / 72) * 4

/** 白线衬底类名，便于导出产物检索 */
const WHITE_BACKING_CLASS = 'vc-wire-white-backing'

/** 缺省线宽（画布单位）：外径 3pt、白线本体 2pt —— 调用方未传时兜底，口径同 stores/nodeTheme */
const DEFAULT_OUTER = 3 * (25.4 / 72) * 4
const DEFAULT_WHITE_INNER = 2 * (25.4 / 72) * 4

/**
 * 取每条导线**可见**的那条路径。
 *
 * X6 3.x 的边里并没有 `x6-edge-line` 类（那是 2.x 的写法），实际结构是
 * `g.x6-cell.x6-edge > path（命中层，stroke=transparent、stroke-width=10）+ path（可见线）+ g.x6-edge-labels`。
 * 因此按「该边内 stroke 不是 transparent / none 的 path」来认，只有一条 path 时也成立。
 */
function wireLinePaths(root: ParentNode): SVGPathElement[] {
  const out: SVGPathElement[] = []
  root.querySelectorAll<SVGGElement>('g.x6-edge').forEach((edge) => {
    Array.from(edge.querySelectorAll<SVGPathElement>(':scope > path')).forEach((p) => {
      const stroke = String(p.style?.stroke || p.getAttribute('stroke') || '')
        .replace(/\s+/g, '')
        .toLowerCase()
      if (!stroke || stroke === 'transparent' || stroke === 'none' || stroke === 'rgba(0,0,0,0)') return
      out.push(p)
    })
  })
  return out
}

/**
 * 是否「白线本体」的描边。
 *
 * 导出前 inlineComputedStyles 会把画布计算样式抄进 inline style（白线可能写成
 * `rgb(255, 255, 255)`），所以属性与 style 都要认，且要归一化后比较。
 */
function isWhiteStroke(el: Element): boolean {
  const raw = String((el as SVGElement).style?.stroke || el.getAttribute('stroke') || '')
    .replace(/\s+/g, '')
    .toLowerCase()
  return raw === '#ffffff' || raw === '#fff' || raw === 'white' || raw === 'rgb(255,255,255)'
}

/**
 * 白线：本体 2pt 白 + 3pt 黑衬底（标准 1.2.1(1)）。
 *
 * <p>白线直接画在白底上等于没有 —— 标准的口径是「白 2pt 压在黑 3pt 之上」，
 * 视觉上是一条带黑边的白线。导出时给每条白线插一条同路径的黑色底衬（插在本体**之前**，
 * SVG 先画在下），并把本体线宽收到 `whiteInner`。
 *
 * <p>只认**满宽**的白线：双色线的白色内层只有 0.8pt（不到外径的 90%），
 * 它是「白/蓝」这类组合的内层色，不是白线本体，不能套衬底。
 */
/**
 * 该边是否已经有外径黑线（画布把白线的黑衬底画在 `wrap` 命中层上，导出会一并带过来）。
 * 有的话就不要再补一条，否则会出现两层一模一样的黑底。
 */
function hasOuterBlackSibling(line: Element, outer: number): boolean {
  const parent = line.parentNode
  if (!parent) return false
  return Array.from(parent.querySelectorAll(':scope > path')).some((p) => {
    if (p === line) return false
    if (Math.abs(strokeWidthOf(p) - outer) > 0.5) return false
    const stroke = String((p as SVGElement).style?.stroke || p.getAttribute('stroke') || '')
      .replace(/\s+/g, '')
      .toLowerCase()
    return stroke === '#000000' || stroke === '#000' || stroke === 'black' || stroke === 'rgb(0,0,0)'
  })
}

function applyWhiteWireBacking(root: ParentNode, outer: number, whiteInner: number): void {
  for (const line of wireLinePaths(root)) {
    if (!isWhiteStroke(line)) continue
    if (strokeWidthOf(line) < outer * 0.9) continue
    const d = line.getAttribute('d')
    if (!d) continue
    // 本体收成 2pt（属性与 inline style 同步写，后者优先级更高）
    line.setAttribute('stroke-width', String(whiteInner))
    line.style?.setProperty('stroke-width', String(whiteInner))
    // 画布侧已经把黑衬底画在 wrap 层 → 导出不重复补
    if (hasOuterBlackSibling(line, outer)) continue
    const backing = line.ownerDocument.createElementNS('http://www.w3.org/2000/svg', 'path')
    backing.setAttribute('class', WHITE_BACKING_CLASS)
    backing.setAttribute('d', d)
    backing.setAttribute('fill', 'none')
    backing.setAttribute('stroke', '#000000')
    backing.setAttribute('stroke-width', String(outer))
    backing.setAttribute('stroke-linecap', 'round')
    backing.setAttribute('stroke-linejoin', 'round')
    line.parentNode?.insertBefore(backing, line)
  }
}

/** 黑芯线类名，便于导出产物检索（与画布选择器无交集，不会被误当交互元素） */
const CORE_CLASS = 'vc-wire-core'

/** 导线标签提升层类名（把散落在各条边里的标签汇总到图层末尾） */
const LABEL_LAYER_CLASS = 'vc-edge-label-layer'

/**
 * 取元素生效的 stroke-width：inline style 优先于属性（导出前 inlineComputedStyles
 * 会把画布计算样式写进 style，直接读属性会拿到过时的历史线宽）。
 */
function strokeWidthOf(el: Element): number {
  const raw = (el as SVGElement).style?.strokeWidth || el.getAttribute('stroke-width') || ''
  const value = parseFloat(raw)
  return Number.isFinite(value) ? value : 0
}

/**
 * 双线叠加：给可见导线（path.x6-edge-line）补一条同路径的黑色细芯线，
 * 芯线插在原线之后（DOM 后画 = 视觉上层），与样图「先彩后黑」的成对画法一致。
 *
 * 只处理线宽 >= CORE_MIN_WIDTH 的线：单色边与双色主边画布标准线宽为 3px（命中），
 * 双色内层与绞接点串联线为 0.8px（跳过，否则黑芯会整条盖住彩色内层）。
 */
export function applyWireCoreLines(root: ParentNode): void {
  const lines = root.querySelectorAll<SVGPathElement>('path.x6-edge-line')
  lines.forEach((line) => {
    const d = line.getAttribute('d')
    if (!d || strokeWidthOf(line) < CORE_MIN_WIDTH) return
    // 白线不补黑芯：它的黑边由 applyWhiteWireBacking 画的 3pt 衬底负责，
    // 再叠一条 0.8pt 黑芯会把 2pt 的白本体压没。
    if (isWhiteStroke(line)) return
    // 幂等守卫：已是芯线则跳过，避免重复调用时在同一条彩线后叠加多条
    if (line.nextElementSibling?.classList.contains(CORE_CLASS)) return
    const core = line.ownerDocument.createElementNS('http://www.w3.org/2000/svg', 'path')
    core.setAttribute('class', CORE_CLASS)
    core.setAttribute('d', d)
    core.setAttribute('fill', 'none')
    core.setAttribute('stroke', '#000000')
    core.setAttribute('stroke-width', String(CORE_STROKE_WIDTH))
    core.setAttribute('stroke-linecap', 'round')
    core.setAttribute('stroke-linejoin', 'round')
    line.parentNode?.insertBefore(core, line.nextSibling)
  })
}

/**
 * 线色标签白底：把 g.x6-edge-label 强化为样图口径 —— 不透明白底矩形 + 黑色文字。
 *
 * 底框几何沿用 X6 机制已写进 rect 的 width/height + transform（平移居中，x/y 属性为空是正常的），
 * 缺失 rect 时只改文字色、不猜尺寸（没有 ref 数据的 rect 补了也会错位）。
 *
 * ⚠️ 必须**属性与 inline style 同时写**：导出前 `inlineComputedStyles` 已把画布的计算样式
 * 抄进每个元素的 `style`（rect 是 `fill:rgb(255,255,255)`、文字是 `fill:rgb(85,85,85)`），
 * 而 CSS 的 inline style 优先级高于 presentation attribute —— 只 `setAttribute('fill',…)`
 * 在浏览器/Inkscape 里会被 style 压掉（实测导出仍是 #555555 灰字，白底也可能被
 * `normalizeNoPaintFills` 归一的 `fill:none` 压掉）。两者都写才是各解析器都认的口径。
 */
export function normalizeEdgeLabels(root: ParentNode): void {
  const labels = root.querySelectorAll<SVGGElement>('g.x6-edge-label')
  labels.forEach((group) => {
    const text = group.querySelector('text')
    if (!text) return
    const rect = group.querySelector('rect')
    if (rect) {
      rect.setAttribute('fill', '#ffffff')
      rect.setAttribute('stroke', 'none')
      const rectStyle = (rect as SVGElement).style
      rectStyle?.setProperty('fill', '#ffffff')
      rectStyle?.setProperty('stroke', 'none')
    }
    text.setAttribute('fill', '#000000')
    ;(text as SVGElement).style?.setProperty('fill', '#000000')
  })
}

/**
 * 把导线标签提升到最上层（汇总到一个独立图层）。
 *
 * 为什么必须做：X6 每个图元是独立的一层 —— 结构是
 * `viewport > stage > g.x6-cell.x6-edge（每条边一个）> g.x6-edge-labels > g.x6-edge-label`。
 * 标签只是**自己那条边**的子节点，所以它的白底只压得住自己那根线；任何**后画**的导线
 * （DOM 里排在后方的另一个 x6-edge）都会盖在标签上面 —— 表现就是「白底挡不住导线颜色」，
 * 标准图里十字交叉/转角处尤其明显。
 *
 * 做两个动作：① 新建 `g.vc-edge-label-layer` 挂到 stage 末尾；② 把每个 `g.x6-edge-label`
 * 整体搬进去（保持原有先后顺序）。标签自身的 `transform` 是**图坐标绝对值**（祖先链路
 * 除 viewport 外无 transform，且导出已摘掉 viewport 的缩放平移），搬父节点不会位移。
 */
export function raiseEdgeLabels(root: ParentNode): void {
  const stage = root.querySelector<SVGGElement>('g.x6-graph-svg-stage')
  if (!stage) return
  const labels = Array.from(root.querySelectorAll<SVGGElement>('g.x6-edge-label'))
  if (!labels.length) return
  let layer = stage.querySelector<SVGGElement>(`:scope > g.${LABEL_LAYER_CLASS}`)
  if (!layer) {
    layer = stage.ownerDocument.createElementNS('http://www.w3.org/2000/svg', 'g')
    layer.setAttribute('class', LABEL_LAYER_CLASS)
    stage.appendChild(layer)
  }
  labels.forEach((label) => layer.appendChild(label))
}

/**
 * 参考样图导线结构还原入口（双线叠加 + 标签白底 + 标签置顶）。
 * 调用时机：serializeGraphSvg 内 stripTextHalo 之后 —— 那时文字描边已清成 none，
 * 此处只补图形结构与填充色，互不干扰。
 */
export function applyReferenceWireStructure(
  root: ParentNode,
  widths: { outer?: number; whiteInner?: number } = {},
): void {
  // 白线先处理：它的本体要收成 2pt、并插一条 3pt 黑衬底（标准 1.2.1(1)）；
  // 放在芯线之前，芯线那边会按「白色本体」跳过它。
  applyWhiteWireBacking(root, widths.outer ?? DEFAULT_OUTER, widths.whiteInner ?? DEFAULT_WHITE_INNER)
  applyWireCoreLines(root)
  normalizeEdgeLabels(root)
  // 必须在 normalize 之后：先把白底/黑字写好，再整体搬到最上层
  raiseEdgeLabels(root)
}
