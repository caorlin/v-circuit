/**
 * 基于 X6 的画布 SVG 导出工具。
 *
 * 实现思路（与参考电路编辑器一致）：
 * 克隆画布 SVG → 移除交互层/选中框 → 按内容包围盒裁剪 → 内联计算样式 →
 * 把 vue-shape 节点的 foreignObject 替换为原生 SVG（保证 WPS / Illustrator
 * 等不支持 foreignObject 的查看器也能完整显示）→ 序列化下载。
 */
import type { Graph } from '@antv/x6'
import type { SymbolElement, SymbolGeometry, ResolvedSymbol } from '@/components/nodes/symbolElement'
import { resolveGeometry } from '@/components/nodes/symbolElement'
import { FUSE_GEOMETRY, FUSE_LABEL_FONT_SIZE, FUSE_SHAPES, fuseNumberLines } from '@/components/nodes/fuseSymbol'
import { RELAY_GEOMETRY, RELAY_NAME_FONT_SIZE, relayInstanceText } from '@/components/nodes/relaySymbol'
import { GROUND_GEOMETRY, groundDisplayName } from '@/components/nodes/groundSymbol'
import { TERMINAL_GEOMETRY } from '@/components/nodes/terminalSymbol'
import {
  ELEMENT_PLUG_GEOMETRY,
  elementPlugCodeOf,
  elementPlugFrame,
  elementPlugOrientationOf,
} from '@/components/nodes/elementPlugSymbol'
import { JUMP_CAN_GEOMETRY, jumpCanLabel } from '@/components/nodes/jumpCanSymbol'
import { JUMP_LIN_GEOMETRY, jumpLinLabel } from '@/components/nodes/jumpLinSymbol'
import { TWISTED_GEOMETRY } from '@/components/nodes/twistedSymbol'
import { COMPONENT_GEOMETRY, incompleteGeometry } from '@/components/nodes/componentSymbol'
import { themeVarsForShape } from '@/components/nodes/symbolRegistry'
import { PT_TO_UNIT, UNITS_PER_MM } from '@/constants/units'
import { resolveFuseColor, resolveWireWidths, useNodeTheme } from '@/stores/nodeTheme'
import { pluginDisplayLines } from '@/utils/plugin-code'
import { stripTextHalo } from '@/utils/svg-text-halo'
import { applyReferenceWireStructure } from '@/utils/svg-wire-style'

/** 主题单例：导出与画布组件消费同一份 tokens，保证两端不漂移 */
const theme = useNodeTheme()

const SVG_NS = 'http://www.w3.org/2000/svg'
const XLINK_NS = 'http://www.w3.org/1999/xlink'
/** 导出内容四周的留白（画布单位；1 单位 = 1/4 mm，故 20 单位 = 5mm） */
const EXPORT_PADDING = 20

const NODE_FONT = 'Microsoft YaHei, PingFang SC, sans-serif'

/** 节点文字字体：优先取形状样式 tokens 的 fontFamily（画布与导出同源），无覆盖时回落旧常量 */
function fontFamilyOf(tokens: { fontFamily?: string }): string {
  return tokens.fontFamily || NODE_FONT
}

/** 需要转成原生 SVG 渲染的 vue-shape 节点形状 */
const VUE_SHAPES = new Set([
  'circuit-component',
  'circuit-component-incomplete',
  'fuse_box',
  'circuit-ground',
  'circuit-terminal',
  'circuit-element-plug',
  'circuit-jump-can',
  'circuit-jump-lin',
  'circuit-twisted',
  'circuit-power',
  // 继电器与各额定电流保险丝同样是 vue-shape：漏掉会让它们在导出图里
  // 只剩 foreignObject（HTML），WPS / Illustrator 等查看器不渲染 → 元件「消失」
  'circuit-relay',
  ...FUSE_SHAPES,
])

/** SVG 元素需要内联的样式属性 */
const SVG_STYLE_PROPS = [
  'fill',
  'fill-opacity',
  'fill-rule',
  'stroke',
  'stroke-width',
  'stroke-opacity',
  'stroke-linecap',
  'stroke-linejoin',
  'stroke-dasharray',
  'stroke-dashoffset',
  'stroke-miterlimit',
  'opacity',
  'display',
  'visibility',
  'pointer-events',
  'color',
  'font-family',
  'font-size',
  'font-weight',
  'font-style',
  'font-stretch',
  'font-variant',
  'letter-spacing',
  'text-anchor',
  'text-decoration',
  'white-space',
  'paint-order',
  'vector-effect',
  'marker-start',
  'marker-mid',
  'marker-end',
  'cursor',
] as const

interface SerializedGraphSvg {
  source: string
  width: number
  height: number
}

/** 将源元素的计算样式写入目标元素（HTML 元素：foreignObject 内，复制全部计算样式） */
function collectHtmlStyles(source: Element, target: Element) {
  const computed = window.getComputedStyle(source)
  const style = (target as HTMLElement).style
  for (let i = 0; i < computed.length; i += 1) {
    // item() 而非下标访问：仓库开启 noUncheckedIndexedAccess，下标会得到 string | undefined
    const prop = computed.item(i)
    if (!prop || prop.startsWith('--')) continue
    const value = computed.getPropertyValue(prop)
    if (!value) continue
    try {
      style.setProperty(prop, value)
    } catch {
      // 个别只读/异常属性忽略
    }
  }
}

/** 将源元素的计算样式写入目标元素（SVG 元素：只复制渲染相关属性） */
function collectSvgStyles(source: Element, target: Element) {
  const computed = window.getComputedStyle(source)
  const style = (target as SVGElement).style
  for (const prop of SVG_STYLE_PROPS) {
    const value = computed.getPropertyValue(prop)
    if (!value) continue
    try {
      style.setProperty(prop, value)
    } catch {
      // 忽略无效属性
    }
  }
}

/** 平行遍历源/克隆 SVG 树，逐元素内联计算样式 */
function inlineComputedStyles(source: SVGSVGElement, target: SVGSVGElement) {
  const queue: Array<[Element, Element]> = [[source, target]]
  while (queue.length) {
    const [srcEl, dstEl] = queue.shift() as [Element, Element]
    if (srcEl instanceof SVGElement) {
      collectSvgStyles(srcEl, dstEl)
    } else {
      collectHtmlStyles(srcEl, dstEl)
    }

    const srcChildren = Array.from(srcEl.children)
    const dstChildren = Array.from(dstEl.children)
    const len = Math.min(srcChildren.length, dstChildren.length)
    for (let i = 0; i < len; i += 1) {
      const srcChild = srcChildren[i]
      const dstChild = dstChildren[i]
      if (srcChild && dstChild) queue.push([srcChild, dstChild])
    }
  }
}

/** 创建命名空间元素 */
function svgEl(tag: string, attrs: Record<string, string> = {}): SVGElement {
  const el = document.createElementNS(SVG_NS, tag)
  for (const [key, value] of Object.entries(attrs)) {
    el.setAttribute(key, value)
  }
  return el
}

/** 按估算宽度截断文本（画布与导出共用同一实现，见 `@/utils/text-fit`，避免两侧截断不一致） */
import { fitText, textWidth, outsideLabelText } from '@/utils/text-fit'

function textEl(x: number, y: number, content: string, attrs: Record<string, string> = {}): SVGTextElement {
  const el = svgEl('text', {
    x: String(x),
    y: String(y),
    'font-family': NODE_FONT,
    ...attrs,
  }) as SVGTextElement
  el.textContent = content
  return el
}

/** 把声明式符号图元列表（画布与导出共用的符号库移植件）渲染进父元素 */
function appendSymbolElements(parent: Element, elements: SymbolElement[]) {
  for (const el of elements) {
    const node = svgEl(el.tag, el.attrs)
    if (el.text) node.textContent = el.text
    parent.appendChild(node)
  }
}

/**
 * 把解析后的几何（内置或 data.symbol 重绘）放入节点像素坐标：
 * `stretch` = 非均匀拉伸（对应画布 `preserveAspectRatio="none"`，描边随缩放一并变形）；
 * `meet` = 等比 + 居中（对应 `xMidYMid meet`）。
 */
function appendGeometry(
  parent: Element,
  symbol: ResolvedSymbol,
  mode: 'stretch' | 'meet',
  w: number,
  h: number,
  extraAttrs: Record<string, string> = {},
): void {
  const inner = svgEl('g', extraAttrs)
  if (mode === 'stretch') {
    inner.setAttribute('transform', `scale(${w / symbol.viewBoxWidth} ${h / symbol.viewBoxHeight})`)
  } else {
    const scale = Math.min(w / symbol.viewBoxWidth, h / symbol.viewBoxHeight)
    inner.setAttribute(
      'transform',
      `translate(${(w - symbol.viewBoxWidth * scale) / 2} ${(h - symbol.viewBoxHeight * scale) / 2}) scale(${scale})`,
    )
  }
  appendSymbolElements(inner, symbol.elements)
  parent.appendChild(inner)
}

/** 生成主模块/次模块/电源框节点（浅蓝矩形 + 黑色细边，或灰色电源框；data.symbol 重绘几何优先） */
function buildComponentSvg(w: number, h: number, data: Record<string, any>): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  const type = String(data.type ?? '').toLowerCase()
  const isPower = type.includes('power') || type.includes('电源')
  const name = String(data.name ?? data.label ?? data.id ?? '模块')
  const tokens = theme.tokensOf(isPower ? 'circuit-power-box' : 'circuit-component')
  // 三级优先级：节点 data.symbol → 项目级重绘 symbolOf → 内置几何（与画布组件一致）
  const symbol = resolveGeometry(
    data.symbol ?? theme.symbolOf(isPower ? 'circuit-power-box' : 'circuit-component'),
    COMPONENT_GEOMETRY,
    {
      fill: tokens.fill ?? '#c5e5f6',
      stroke: tokens.stroke ?? '#040000',
      sw: String(tokens.strokeWidth ?? 1),
      rx: String(tokens.rx ?? 0),
    },
  )

  if (symbol.custom) {
    // 重绘几何整体按 scale 落位（无 vector-effect 依赖；线宽随节点比例缩放）
    appendGeometry(g, symbol, 'stretch', w, h)
  } else {
    // 画布组件 ComponentNode.vue 把图形画在 140×60 viewBox 里，再靠浏览器
    // `vector-effect="non-scaling-stroke"` 让描边保持 1px。导出产物不能依赖该属性，
    // 因此直接把矩形计算到实际像素坐标系，让描边宽度天然就是 1:1 均匀边框。
    const sx = w / symbol.viewBoxWidth
    const sy = h / symbol.viewBoxHeight
    g.appendChild(
      svgEl('rect', {
        x: String(sx),
        y: String(sy),
        width: String(138 * sx),
        height: String(58 * sy),
        rx: String(tokens.rx ?? 0),
        fill: tokens.fill ?? '#c5e5f6',
        stroke: tokens.stroke ?? '#040000',
        // 符号表口径 1pt，换算成画布单位（见 PT_TO_UNIT）
        'stroke-width': String((tokens.strokeWidth ?? 1) * PT_TO_UNIT),
      }),
    )
  }

  const fontSize = tokens.fontSize ?? 11
  g.appendChild(
    textEl(w / 2, h / 2 + fontSize / 2 + 0.5, fitText(name, fontSize, Math.max(20, w - 16)), {
      'font-family': fontFamilyOf(tokens),
      'font-size': String(fontSize),
      'font-weight': String(tokens.fontWeight ?? 400),
      fill: tokens.fontColor ?? '#000000',
      'text-anchor': 'middle',
    }),
  )
  return g
}

/** 生成部分展示主模块节点：浅蓝底 + 黑色细边，右边框为“断裂/待续”的 S 型波形曲线（data.symbol 重绘几何优先） */
function buildIncompleteSvg(w: number, h: number, data: Record<string, any>): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  const name = String(data.name ?? data.label ?? data.id ?? '模块')
  const tokens = theme.tokensOf('circuit-component-incomplete')
  const symbol = resolveGeometry(
    data.symbol ?? theme.symbolOf('circuit-component-incomplete'),
    incompleteGeometry(w, h),
    {
      fill: tokens.fill ?? '#c5e5f6',
      stroke: tokens.stroke ?? '#040000',
      // 符号表口径 1pt，换算成画布单位（见 PT_TO_UNIT）
      sw: String((tokens.strokeWidth ?? 1) * PT_TO_UNIT),
      rx: String(tokens.rx ?? 0),
    },
  )

  // 内置几何的 viewBox 就是节点尺寸（scale 为 1:1），撕裂边按绝对弧度生成、不会被拉变形；
  // data.symbol / 项目级重绘几何仍按其自身 viewBox 非均匀拉伸（与画布组件同一份数据）。
  appendGeometry(g, symbol, 'stretch', w, h)

  const fontSize = tokens.fontSize ?? 11
  g.appendChild(
    textEl(w / 2, h / 2 + fontSize / 2 + 0.5, fitText(name, fontSize, Math.max(20, w - 20)), {
      'font-family': fontFamilyOf(tokens),
      'font-size': String(fontSize),
      'font-weight': String(tokens.fontWeight ?? 400),
      fill: tokens.fontColor ?? '#000000',
      'text-anchor': 'middle',
    }),
  )
  return g
}

/**
 * 生成保险丝盒节点（灰色框架 + 名称）。
 * 样式与画布组件 `FuseBoxNode.vue` 对齐（主题 tokens：灰填充 + 黑色直角边框）。
 */
function buildFuseBoxSvg(w: number, h: number, data: Record<string, any>): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  const name = String(data.name ?? data.label ?? '保险丝盒')
  const tokens = theme.tokensOf('fuse_box')
  // 符号表口径 1pt，换算成画布单位（见 PT_TO_UNIT）；边框按「描边外缘贴节点边界」内缩半个线宽
  const sw = (tokens.strokeWidth ?? 1) * PT_TO_UNIT
  g.appendChild(
    svgEl('rect', {
      x: String(sw / 2),
      y: String(sw / 2),
      width: String(Math.max(0, w - sw)),
      height: String(Math.max(0, h - sw)),
      rx: String(tokens.rx ?? 0),
      fill: tokens.fill ?? '#dbdddd',
      stroke: tokens.stroke ?? '#000000',
      'stroke-width': String(sw),
    }),
  )
  if (name) {
    const fontSize = tokens.fontSize ?? 12
    // 名称置保险盒右上角、居左对齐（标准 1.11）：右缘贴 w-4，左缘 = 右缘 - 文本宽
    const fitted = fitText(name, fontSize, Math.max(20, w - 8))
    const left = w - 4 - textWidth(fitted, fontSize)
    g.appendChild(
      textEl(left, 4 + fontSize, fitted, {
        'font-family': fontFamilyOf(tokens),
        'font-size': String(fontSize),
        'font-weight': String(tokens.fontWeight ?? 700),
        fill: tokens.fontColor ?? '#374151',
        'text-anchor': 'start',
      }),
    )
  }
  return g
}

/**
 * 生成保险丝符号（内置几何为官方符号库 sym-fuse，viewBox 14.17×22.68）。
 *
 * 与 `FuseNode.vue` 完全同源：几何取自共享的 `FUSE_GEOMETRY`（data.symbol 重绘优先）；
 * 组件用 `preserveAspectRatio="none"` 把符号坐标拉伸到节点尺寸、描边随之一并缩放 →
 * 这里用等价的 `scale` 变换，导出与画布逐像素一致。熔丝色注入组的 `color`，
 * 图元内 `currentColor` 的解析方式与符号库 `<use color=…>` 相同。
 */
function buildFuseSvg(
  shape: string,
  w: number,
  h: number,
  data: Record<string, any>,
): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  // 熔丝色走主题感知解析（项目覆盖 → 登记色 → data 覆盖 → 大容量白）
  const color = resolveFuseColor(shape, data)
  const symbol = resolveGeometry(data.symbol ?? theme.symbolOf('fuse'), FUSE_GEOMETRY)
  appendGeometry(g, symbol, 'stretch', w, h, { style: `color:${color}` })

  // 编号容量：与画布 `FuseNode.vue` 一致，画在符号右侧（编号在上、容量在下，两行左对齐）。
  // 无编号（名称等于自动 id / 调色板默认名 / 无名称）时整块不画；编号与容量相同时只画一行。
  const lines = fuseNumberLines(data, shape)
  if (lines.length) {
    const tokens = theme.tokensOf('fuse')
    const fontSize = FUSE_LABEL_FONT_SIZE
    const lineH = fontSize * 1.15
    const x = w + 4
    const top = h / 2 - (lines.length * lineH) / 2
    lines.forEach((line, i) => {
      g.appendChild(
        // 编号容量画在符号**右侧**（框外）→ 与对接插件/元件插头/转接符同一套「外侧文本」预算口径。
        // 画布侧 `FuseNode.vue` 走 `fuseNumberLines` 拆行后同样按该预算截断。
        textEl(x, top + i * lineH + fontSize, outsideLabelText(line, fontSize), {
          'font-family': fontFamilyOf(tokens),
          'font-size': String(fontSize),
          fill: tokens.fontColor ?? '#111827',
          'text-anchor': 'start',
          class: 'vc-node-note',
        }),
      )
    })
  }
  return g
}

/**
 * 生成继电器符号（内置几何为官方符号库 sym-relay，viewBox 158.08×55.93）。
 * 几何与 `RelayNode.vue` 同源（共享 `RELAY_GEOMETRY`，data.symbol 重绘优先），
 * `scale` 变换对应画布的 `preserveAspectRatio="none"` 拉伸。
 */
function buildRelaySvg(w: number, h: number, data: Record<string, any>): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  const symbol = resolveGeometry(
    data.symbol ?? theme.symbolOf('circuit-relay'),
    RELAY_GEOMETRY,
    themeVarsForShape('circuit-relay'),
  )
  appendGeometry(g, symbol, 'stretch', w, h)

  // 编号/名称：与画布 `RelayNode.vue` 一致，置继电器框右上角、居左对齐（标准 1.11）。
  // **只在确有真实名称时才画**（无名称→ 空串，不产生多余的空 <text>）——
  // 符号本体自带通用名「继电器」已由几何画在框内右侧，右上角再兜底同名会重复。
  // 文字用与画布**同一函数** `relayInstanceText(data, w)` 截断（同一像素上限，不压引脚号），
  // 保证同一长名「画布可见文字 == 导出可见文字」。
  const name = relayInstanceText(data, w)
  if (name) {
    const tokens = theme.tokensOf('circuit-relay')
    const fontSize = RELAY_NAME_FONT_SIZE
    // 文本整块右缘贴 w-4，左缘 = 右缘 - 文本宽，实现「居左对齐」
    const left = w - 4 - textWidth(name, fontSize)
    g.appendChild(
      textEl(left, 2 + fontSize, name, {
        'font-family': fontFamilyOf(tokens),
        'font-size': String(fontSize),
        fill: tokens.fontColor ?? '#000000',
        'text-anchor': 'start',
      }),
    )
  }
  return g
}

/** 生成搭铁点符号：三条递减横线（最长在上），编号在下方；几何与画布 `GroundNode.vue` 同源（groundSymbol.ts，data.symbol 重绘优先） */
function buildGroundSvg(w: number, h: number, data: Record<string, any>): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  // 编号判据与画布**同源**（groundDisplayName：名称无效→'GND'），不再用 `data.name ?? 'GND'`
  // —— 否则无名称/占位名接地会出现「画布 GND、导出空白/一截 circuit-…」的口径分裂。
  const label = groundDisplayName(data)
  const tokens = theme.tokensOf('circuit-ground')
  const symbol = resolveGeometry(data.symbol ?? theme.symbolOf('circuit-ground'), GROUND_GEOMETRY, {
    stroke: tokens.stroke ?? '#111827',
  })
  // 画布是「符号铺满节点框 + 编号紧跟框外下方」；导出镜像该布局：符号区 = 整个节点框。
  // ⚠️ 必须用 stretch（preserveAspectRatio="none"）：接地几何 viewBox 60×28（比例 2.14）
  // 与节点框 19.476×6.068（比例 3.21）不一致，用 meet 会在框内留白 —— 导出的实际墨迹
  // 只有 3.25×0.94mm，量出来就跟《节点高度和宽度》的 4.869×1.517mm 对不上。
  appendGeometry(g, symbol, 'stretch', w, h)
  const fontSize = tokens.fontSize ?? 9
  g.appendChild(
    textEl(w / 2, h + fontSize + 1, fitText(label, fontSize, Math.max(20, w - 8)), {
      'font-family': fontFamilyOf(tokens),
      'font-size': String(fontSize),
      'font-weight': String(tokens.fontWeight ?? 600),
      fill: tokens.fontColor ?? '#111827',
      'text-anchor': 'middle',
      class: 'vc-node-note',
    }),
  )
  return g
}

/**
 * 对接插件的「插件标识」各行文本（`CN08` / `IP69`）。
 *
 * 判据与画布 `TerminalNode.vue` 共用 `@/utils/plugin-code#pluginDisplayLines`
 * （**名称优先**、按空白/分隔符拆行），保证画布与导出不漂移。
 */
function pluginCodeOf(data: Record<string, any>): string[] {
  return pluginDisplayLines(data)
}

/**
 * 生成对接插件符号（白色外壳 + 顶部引线 + 拱形 + 中央黑色矩形本体 + 底部引线；插件标识在节点左侧）。
 *
 * 几何与缩放**必须与画布组件 `TerminalNode.vue` 完全一致**：共享 `TERMINAL_GEOMETRY`
 * （data.symbol 重绘优先）、同一 `preserveAspectRatio="xMidYMid meet"`（等比缩放 + 居中）。
 */
function buildTerminalSvg(w: number, h: number, data: Record<string, any>): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  const tokens = theme.tokensOf('circuit-terminal')
  const symbol = resolveGeometry(
    data.symbol ?? theme.symbolOf('circuit-terminal'),
    TERMINAL_GEOMETRY,
    { stroke: tokens.stroke ?? '#111827' },
  )
  appendGeometry(g, symbol, 'meet', w, h)

  // 插件对编号：画布上是节点**右侧**的 HTML 文本（left:100% + 4px 间距、垂直居中、左对齐），
  // 插件对名称分两行（`CN08` / `IP69`），整块垂直居中，与 TerminalNode.vue 一致。
  // 侧别依据《电器符号》符号表与标准 1.4：编号在接插件右侧、针脚号在左侧。
  const codeLines = pluginCodeOf(data)
  if (codeLines.length) {
    const fontSize = tokens.fontSize ?? 10
    const lineH = fontSize * 1.25
    const top = h / 2 - (codeLines.length * lineH) / 2
    // 每行按「外侧文本统一预算」截断（与画布 TerminalNode.vue 同一函数/同一预算）
    codeLines.forEach((line, i) => {
      g.appendChild(
        textEl(w + 4, top + i * lineH + lineH / 2, outsideLabelText(line, fontSize), {
          'font-family': fontFamilyOf(tokens),
          'font-size': String(fontSize),
          fill: tokens.fontColor ?? '#111827',
          'text-anchor': 'start',
          dy: '0.35em',
          // 框外标注：导出时会被提到节点组外（见 serializeGraphSvg 的「提端口/提标注」）
          class: 'vc-node-note',
        }),
      )
    })
  }
  // 针脚号：画布上是节点**左侧**的 HTML 文本（right:100% + 4px 间距、右对齐、垂直居中），
  // 取 `data.pinNumber`（与画布 `TerminalNode.vue` 同一来源）
  const pinNo = String(data.pinNumber ?? '').trim()
  if (pinNo) {
    const fontSize = tokens.fontSize ?? 10
    g.appendChild(
      textEl(-4, h / 2, outsideLabelText(pinNo, fontSize), {
        'font-family': fontFamilyOf(tokens),
        'font-size': String(fontSize),
        fill: tokens.fontColor ?? '#111827',
        'text-anchor': 'end',
        dy: '0.35em',
        class: 'vc-node-note',
      }),
    )
  }
  return g
}

/**
 * vue-shape 回退图形画到节点框**左侧**的部分（对接插件的**针脚号**，位于插件左侧；
 * 以及元件插头「引线朝右」时的编号，见 ElementPlugNode.vue 的 plug-code--left）。
 * 与右溢出口径一致：按估算文本宽度取最大值，供裁剪范围外扩，否则文字会被 viewBox 裁掉。
 * 外侧文本先按统一预算截断，再取宽度 —— 与实际绘制一致。
 */
function vueNodeLeftOverflow(graph: Graph): number {
  let overflow = 0
  for (const node of graph.getNodes()) {
    if (node.shape === 'circuit-terminal') {
      const fontSize = theme.tokensOf('circuit-terminal').fontSize ?? 10
      const pin = String((node.getData() as Record<string, any>)?.pinNumber ?? '').trim()
      if (pin) overflow = Math.max(overflow, 4 + textWidth(outsideLabelText(pin, fontSize), fontSize))
    } else if (node.shape === 'circuit-element-plug') {
      // 仅「引线朝右」（orientation='right'）时编号画在左侧，与 buildElementPlugSvg 同判据
      const data = (node.getData() as Record<string, any>) || {}
      if (elementPlugOrientationOf(data) === 'right') {
        const fontSize = theme.tokensOf('circuit-element-plug').fontSize ?? 10
        overflow = Math.max(
          overflow,
          4 + textWidth(outsideLabelText(elementPlugCodeOf(data), fontSize), fontSize),
        )
      }
    }
  }
  return overflow
}

/**
 * vue-shape 回退图形画到节点框**右侧**的部分（对接插件的插件对编号、保险丝的编号容量、
 * 元件插头的编号、转接符的说明文字）。
 * 与左溢出口径一致：按估算文本宽度取最大值，供裁剪范围外扩，否则文字会被 viewBox 裁掉。
 * 外侧文本先按统一预算截断，再取宽度 —— 与实际绘制一致。
 */
function vueNodeRightOverflow(graph: Graph): number {
  let overflow = 0
  const bump = (text: string, fontSize: number) => {
    if (text) overflow = Math.max(overflow, 4 + textWidth(text, fontSize))
  }
  for (const node of graph.getNodes()) {
    const data = (node.getData() as Record<string, any>) || {}
    if (node.shape === 'circuit-terminal') {
      // 与 buildTerminalSvg 同口径：插件对编号拆行后逐行截断取宽
      const fontSize = theme.tokensOf('circuit-terminal').fontSize ?? 10
      for (const line of pluginCodeOf(data)) {
        bump(outsideLabelText(line, fontSize), fontSize)
      }
    } else if (FUSE_SHAPES.has(node.shape)) {
      // 与 buildFuseSvg 同口径：本地决定画哪几行、并按外侧预算截断，
      // 避免溢出量与实际绘制不一致（否则超长编号会让留白按完整名多留）
      for (const line of fuseNumberLines(data, node.shape)) {
        bump(outsideLabelText(line, FUSE_LABEL_FONT_SIZE), FUSE_LABEL_FONT_SIZE)
      }
    } else if (node.shape === 'circuit-element-plug') {
      // 「引线朝右」时编号在左侧（计入 vueNodeLeftOverflow），不再计右侧溢出
      if (elementPlugOrientationOf(data) !== 'right') {
        const fontSize = theme.tokensOf('circuit-element-plug').fontSize ?? 10
        bump(outsideLabelText(elementPlugCodeOf(data), fontSize), fontSize)
      }
    } else if (node.shape === 'circuit-jump-can') {
      const fontSize = theme.tokensOf('circuit-jump-can').fontSize ?? 10
      bump(outsideLabelText(jumpCanLabel(data), fontSize), fontSize)
    } else if (node.shape === 'circuit-jump-lin') {
      const fontSize = theme.tokensOf('circuit-jump-lin').fontSize ?? 10
      bump(outsideLabelText(jumpLinLabel(data), fontSize), fontSize)
    }
  }
  return overflow
}

/** 生成双绞线标记（两条交叉斜线 + 两端半圆；几何与画布 `TwistedPairNode.vue` 同源（twistedSymbol.ts，data.symbol 重绘优先）） */
function buildTwistedSvg(w: number, h: number, data: Record<string, any>): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  const symbol = resolveGeometry(
    data.symbol ?? theme.symbolOf('circuit-twisted'),
    TWISTED_GEOMETRY,
    { stroke: theme.tokensOf('circuit-twisted').stroke ?? '#123c5c' },
  )
  appendGeometry(g, symbol, 'meet', w, h)
  return g
}

/**
 * 生成元件插头符号（白色外壳 + 中央黑芯 + 半圆拱 + 底部引线；编号标识默认在节点**右侧**）。
 *
 * 几何与缩放**必须与画布组件 `ElementPlugNode.vue` 完全一致**：共享 `ELEMENT_PLUG_GEOMETRY`
 * （data.symbol 重绘优先）、同一 `preserveAspectRatio="xMidYMid meet"`（等比缩放 + 居中）、
 * 以及同一份朝向渲染框 `elementPlugFrame`（viewBox 尺寸 + 内容旋转，见 elementPlugSymbol.ts）。
 * 因需在缩放层内再叠 frame 旋转，meet 缩放样板在此内联 —— 数值口径与 `appendGeometry('meet')` 一致。
 */
function buildElementPlugSvg(w: number, h: number, data: Record<string, any>): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  const tokens = theme.tokensOf('circuit-element-plug')
  const symbol = resolveGeometry(
    data.symbol ?? theme.symbolOf('circuit-element-plug'),
    ELEMENT_PLUG_GEOMETRY,
    { stroke: tokens.stroke ?? '#111827' },
  )
  // 朝向（引线指向）：viewBox 与内容旋转与画布同源；横放时 viewBox 换成 vh×vw 并平移回原点
  const orientation = elementPlugOrientationOf(data)
  const frame = elementPlugFrame(orientation, symbol.viewBoxWidth, symbol.viewBoxHeight)
  const inner = svgEl('g')
  const scale = Math.min(w / frame.width, h / frame.height)
  inner.setAttribute(
    'transform',
    `translate(${(w - frame.width * scale) / 2} ${(h - frame.height * scale) / 2}) scale(${scale})`,
  )
  const content = svgEl('g', frame.transform ? { transform: frame.transform } : {})
  appendSymbolElements(content, symbol.elements)
  inner.appendChild(content)
  g.appendChild(inner)

  const fontSize = tokens.fontSize ?? 10
  // 编号标识：画布上是节点**右侧**的 HTML 文本（left:100% + 4px 间距、垂直居中），导出镜像该布局；
  // 引线朝右时画布把编号挪到**左侧**（plug-code--left，避免压引线），此处保持同一侧。
  // 按「外侧文本统一预算」截断（outsideLabelText）—— 与画布 ElementPlugNode.vue 同一函数/同一预算。
  const code = outsideLabelText(elementPlugCodeOf(data), fontSize)
  if (code) {
    const onLeft = orientation === 'right'
    g.appendChild(
      textEl(onLeft ? -4 : w + 4, h / 2, code, {
        'font-family': fontFamilyOf(tokens),
        'font-size': String(fontSize),
        fill: tokens.fontColor ?? '#111827',
        'text-anchor': onLeft ? 'end' : 'start',
        dy: '0.35em',
        class: 'vc-node-note',
      }),
    )
  }
  return g
}

/**
 * 生成「至CAN / 至LIN系统原理图」转接符（一条波浪线；说明文字在节点**右侧**）。
 * CAN / LIN 共用本函数，仅几何与默认文案不同（差异走入参）。
 *
 * 几何与缩放**必须与画布组件 `JumpCanNode.vue` / `JumpLinNode.vue` 完全一致**：
 * 共享各自 `*_GEOMETRY`（data.symbol 重绘优先）、同一 `preserveAspectRatio="xMidYMid meet"`。
 */
function buildJumpSvg(
  w: number,
  h: number,
  data: Record<string, any>,
  themeKey: string,
  builtin: SymbolGeometry,
  labelOf: (d: Record<string, any>) => string,
): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  const tokens = theme.tokensOf(themeKey)
  const symbol = resolveGeometry(data.symbol ?? theme.symbolOf(themeKey), builtin, {
    stroke: tokens.stroke ?? '#111827',
  })
  appendGeometry(g, symbol, 'meet', w, h)

  const fontSize = tokens.fontSize ?? 10
  // 说明文字：画布上是节点**右侧**的 HTML 文本（left:100% + 4px 间距、垂直居中）。
  // 按「外侧文本统一预算」截断（outsideLabelText）—— 与画布 Jump*Node.vue 同一函数/同一预算。
  const label = outsideLabelText(labelOf(data), fontSize)
  if (label) {
    g.appendChild(
      textEl(w + 4, h / 2, label, {
        'font-family': fontFamilyOf(tokens),
        'font-size': String(fontSize),
        fill: tokens.fontColor ?? '#111827',
        'text-anchor': 'start',
        dy: '0.35em',
        class: 'vc-node-note',
      }),
    )
  }
  return g
}

/** 生成线束图元（一束并排导线：每根一根横线，左右两端各标一次线号，标准 1.2.5 示例） */
function buildHarnessSvg(w: number, h: number, data: Record<string, any>): SVGGElement {
  const g = svgEl('g', { class: 'x6-export-node' }) as SVGGElement
  const tokens = theme.tokensOf('circuit-power')
  const raw = Array.isArray(data?.labels) && data.labels.length ? data.labels : ['']
  const labels: string[] = raw.map((x: any) => String(x ?? ''))
  const n = labels.length
  const rowH = h / n
  const labelW = Math.min(40, Math.max(24, w * 0.12))
  const fontSize = tokens.fontSize ?? 10
  labels.forEach((no, i) => {
    const y = rowH * (i + 0.5)
    if (no) {
      // 左端线号：右对齐贴在横线起点左侧
      g.appendChild(
        textEl(labelW - 4, y, fitText(no, fontSize, labelW - 6), {
          'font-family': fontFamilyOf(tokens),
          'font-size': String(fontSize),
          fill: tokens.fontColor ?? '#111827',
          'text-anchor': 'end',
          dy: '0.35em',
        }),
      )
    }
    // 横线：两端各留出 labelW 给线号
    g.appendChild(
      svgEl('line', {
        x1: String(labelW),
        y1: String(y),
        x2: String(w - labelW),
        y2: String(y),
        stroke: tokens.stroke ?? '#111827',
        'stroke-width': '1.2',
      }),
    )
    if (no) {
      // 右端线号：与左端同样式，居左对齐贴在横线终点右侧
      g.appendChild(
        textEl(w - labelW + 4, y, fitText(no, fontSize, labelW - 6), {
          'font-family': fontFamilyOf(tokens),
          'font-size': String(fontSize),
          fill: tokens.fontColor ?? '#111827',
          'text-anchor': 'start',
          dy: '0.35em',
        }),
      )
    }
  })
  return g
}

/** 根据形状生成节点的原生 SVG 渲染 */
function buildNodeFallback(shape: string, w: number, h: number, data: Record<string, any>): SVGGElement | null {
  switch (shape) {
    case 'circuit-component':
      return buildComponentSvg(w, h, data)
    case 'circuit-component-incomplete':
      return buildIncompleteSvg(w, h, data)
    case 'fuse_box':
      return buildFuseBoxSvg(w, h, data)
    case 'circuit-ground':
      return buildGroundSvg(w, h, data)
    case 'circuit-terminal':
      return buildTerminalSvg(w, h, data)
    case 'circuit-element-plug':
      return buildElementPlugSvg(w, h, data)
    case 'circuit-jump-can':
      return buildJumpSvg(w, h, data, 'circuit-jump-can', JUMP_CAN_GEOMETRY, jumpCanLabel)
    case 'circuit-jump-lin':
      return buildJumpSvg(w, h, data, 'circuit-jump-lin', JUMP_LIN_GEOMETRY, jumpLinLabel)
    case 'circuit-twisted':
      return buildTwistedSvg(w, h, data)
    case 'circuit-power':
      return buildHarnessSvg(w, h, data)
    case 'circuit-relay':
      return buildRelaySvg(w, h, data)
    default:
      // 各额定电流保险丝（fuse_5a / fuse_10a / … / fuse_large）
      return FUSE_SHAPES.has(shape) ? buildFuseSvg(shape, w, h, data) : null
  }
}

/**
 * 把 vue-shape 节点的 foreignObject（HTML）替换为原生 SVG 渲染。
 * 原因：foreignObject 只在浏览器里显示，多数 SVG 查看器（照片/Illustrator/WPS 等）
 * 不支持，导致节点显示不全。
 */
function replaceVueNodesWithSvg(graph: Graph, clone: SVGSVGElement) {
  const nodeGroups = new Map<string, SVGGElement>()
  clone.querySelectorAll<SVGGElement>('g.x6-node').forEach((g) => {
    const id = g.getAttribute('data-cell-id')
    if (id) nodeGroups.set(id, g)
  })

  for (const node of graph.getNodes()) {
    if (!VUE_SHAPES.has(node.shape)) continue
    const group = nodeGroups.get(node.id)
    if (!group) continue
    const fo = group.querySelector('foreignObject')
    if (!fo) continue

    const w = parseFloat(fo.getAttribute('width') || '') || node.getSize().width
    const h = parseFloat(fo.getAttribute('height') || '') || node.getSize().height
    const fallback = buildNodeFallback(node.shape, w, h, (node.getData() as Record<string, any>) || {})
    if (!fallback) continue

    group.insertBefore(fallback, fo)
    fo.remove()
  }
}

/** `transparent` / 全透明 rgba —— 这些值在非浏览器解析器里会被回落成黑色 */
function isNoPaint(value: string): boolean {
  const v = value.trim().toLowerCase()
  return v === 'transparent' || /^rgba\(\s*0\s*,\s*0\s*,\s*0\s*,\s*0\s*\)$/.test(v)
}

/**
 * 把「不填充」的写法统一成 `fill="none"`。
 *
 * <p>**为什么必须做**：导出的目标查看器是 WPS / Illustrator / PDF 转换器等**非浏览器**渲染器，
 * 它们不认 `transparent` 这个颜色关键字，会把它回落成**黑色填充**。本项目有两处踩到这个坑：
 * <ul>
 *   <li>对接插件外壳（`terminalSymbol.ts` 的 11.15×28 定位框）→ 整个插件被涂成一块黑板，
 *       还把左侧针脚号压住；</li>
 *   <li>端口连接桩圆（`CircuitDiagramViewer.PORT_GROUPS` / `harnessPorts` / `relayPorts`，
 *       以及 `inlineComputedStyles` 写进 style 的 `rgba(0,0,0,0)`）→ 从「白底蓝环」变成实心黑点。</li>
 * </ul>
 *
 * <p>`none` 与 `transparent` 在这里视觉等价（都不绘制），但 `none` 是 SVG 原生关键字，任何解析器都认。
 * 画布侧保留 `transparent` 不动 —— 浏览器里两者等价，而端口圆改成 `none` 会缩小 X6 的命中区域
 * （`fill:none` 时圆内部不再接收指针事件），影响手动接线的手感。
 */
function normalizeNoPaintFills(root: ParentNode): void {
  root.querySelectorAll<SVGElement>('[fill]').forEach((el) => {
    if (isNoPaint(el.getAttribute('fill') ?? '')) el.setAttribute('fill', 'none')
  })
  // inlineComputedStyles 把计算样式写进了 style，优先级高于属性，必须一并处理
  root.querySelectorAll<SVGElement>('[style]').forEach((el) => {
    const style = el.style
    if (style && isNoPaint(style.fill)) style.setProperty('fill', 'none')
  })
}

/** 序列化当前画布为 SVG 字符串，并返回尺寸信息 */
function serializeGraphSvg(graph: Graph): SerializedGraphSvg | null {
  const svg = graph.container.querySelector<SVGSVGElement>('svg.x6-graph-svg')
  if (!svg) return null

  const clone = svg.cloneNode(true) as SVGSVGElement

  // 移除交互层：选中框、节点工具、装饰层，避免导出到文件中
  clone
    .querySelectorAll(
      '.x6-widget-selection, .x6-graph-svg-overlay, .x6-graph-svg-decorator, .x6-node-tools',
    )
    .forEach((el) => el.remove())
  clone.querySelectorAll('.x6-selected').forEach((el) => el.classList.remove('x6-selected'))

  // 还原视口平移/缩放变换，使导出内容为 1:1 原始坐标
  const viewport = clone.querySelector<SVGGElement>('g.x6-graph-svg-viewport')
  viewport?.removeAttribute('transform')

  // 内容包围盒（本地坐标），外扩留白
  const bbox = graph.getContentArea({ useCellGeometry: false })
  // 左右两侧留白分别要容得下画在节点框外的文字：左侧是对接插件的插件标识，
  // 右侧是保险丝的编号容量标注。否则会被 viewBox 裁掉。
  const padLeft = Math.max(EXPORT_PADDING, vueNodeLeftOverflow(graph))
  const padRight = Math.max(EXPORT_PADDING, vueNodeRightOverflow(graph))
  const width = Math.max(1, Math.ceil(bbox.width) + padLeft + padRight)
  const height = Math.max(1, Math.ceil(bbox.height) + EXPORT_PADDING * 2)
  const x = Math.floor(bbox.x) - padLeft
  const y = Math.floor(bbox.y) - EXPORT_PADDING

  /**
   * 根节点尺寸写成**真实毫米**，viewBox 仍是画布单位 —— 两者配合把「1 单位 = 0.25mm」的
   * 画布口径带进导出文件。Illustrator / CorelDRAW 打开后，节点宽高与《节点高度和宽度》
   * 表格逐项相等（如接地 4.869×1.517mm、对接插件 2.78×6.978mm、继电器 55.415×19.38mm）。
   */
  const mmOf = (units: number) => `${Number((units / UNITS_PER_MM).toFixed(3))}mm`
  clone.setAttribute('width', mmOf(width))
  clone.setAttribute('height', mmOf(height))
  clone.setAttribute('viewBox', `${x} ${y} ${width} ${height}`)
  clone.setAttribute('xmlns', SVG_NS)
  clone.setAttribute('xmlns:xlink', XLINK_NS)
  clone.removeAttribute('style')

  // 先内联计算样式，保证脱离页面后样式一致
  inlineComputedStyles(svg, clone)

  // 将 vue-shape 节点的 foreignObject 替换为原生 SVG
  replaceVueNodesWithSvg(graph, clone)

  // 统一「不填充」写法：transparent / rgba(0,0,0,0) → none（非浏览器解析器会把 transparent 当黑色）
  normalizeNoPaintFills(clone)

  // 清除文本的白色描边光晕：画布依赖 `paint-order: stroke`（浏览器支持）让白边先画、
  // 黑字后画，但很多 SVG 查看器不支持该属性，白边会盖住黑字变成白块。
  // 这里只清理 text / tspan 的描边，绝不动图形元素（元件框、导线）的 stroke。
  stripTextHalo(clone)

  // 导线结构对齐参考样图：彩色粗线补黑色细芯线（双线叠加）、白线补 3pt 黑衬底 + 2pt 白本体、
  // 线色标签改白底黑字。必须放在 stripTextHalo 之后：文字描边清完再补图形结构，两者互不覆盖。
  applyReferenceWireStructure(clone, resolveWireWidths())

  // 白色背景
  const background = document.createElementNS(SVG_NS, 'rect')
  background.setAttribute('x', String(x))
  background.setAttribute('y', String(y))
  background.setAttribute('width', String(width))
  background.setAttribute('height', String(height))
  background.setAttribute('fill', '#ffffff')
  background.style.setProperty('fill', '#ffffff')

  /**
   * 压平 X6 的 `viewport → stage` 包裹层。
   *
   * <p>X6 把**所有** cell 组挂在同一个 `g.x6-graph-svg-stage` 里，外层还有
   * `g.x6-graph-svg-viewport`。Illustrator / CorelDRAW 这类编辑器的选择规则是
   * 「单击选中最外层组」——于是点任意一个节点，选中的都是那个包含全图的 `<g>`，
   * 表现为「选中一个节点就选中了所有节点」，且不能单独拖动/改色。
   *
   * <p>导出文件不需要保留画布的运行期层级，直接把 cell 组提成 `<svg>` 根节点的
   * 兄弟节点（背景 rect 排在最前当底）。这样每个节点/导线在 AI 里都是一个独立对象。
   *
   * <p>⚠️ 必须放在 `inlineComputedStyles` 之后：那一步依赖「原 DOM ↔ 克隆 DOM」
   * 同序配对，先改结构会让样式错位到别的元素上。
   */
  const viewportEl = clone.querySelector<SVGGElement>('g.x6-graph-svg-viewport')
  const stageEl = viewportEl?.querySelector<SVGGElement>('g.x6-graph-svg-stage') ?? null
  if (viewportEl && stageEl) {
    clone.appendChild(background)
    // 逐个搬迁而不是整体搬 stage：保留每个 cell 自己的 transform，层级只剩一层
    for (const cell of Array.from(stageEl.children)) {
      // raiseEdgeLabels 建的 `g.vc-edge-label-layer` 同样要拆：它是个根级 <g>，
      // 留着会让「点一个线号选中所有线号」。标签本来就是绝对坐标、且排在最后，
      // 逐个搬进根节点后层级（z 序）不变。
      if (cell.getAttribute('class')?.includes('vc-edge-label-layer')) {
        for (const label of Array.from(cell.children)) {
          clone.appendChild(label)
        }
        continue
      }
      clone.appendChild(cell)
    }
    // viewport 里剩下的 primer（网格）/ decorator / overlay 都是画布运行期装饰，一并丢掉
    viewportEl.remove()

    /**
     * 把端口（mini 插头 / 连接桩）从节点组里提出来，挂成根节点的独立对象。
     *
     * <p>端口是**伸出节点边框**的：模块框插头上下各探出 16 单位、对接插件 5、接地 2.5。
     * 留在 `g.x6-cell.x6-node` 里，Illustrator 算出的组包围盒就比节点大一圈 ——
     * 用户看到的是「选中后范围太大」，而继电器这类端口贴在边上的形状反而正常。
     *
     * <p>做法：端口自己的 transform 是**节点局部坐标**（如 `matrix(1,0,0,1,62.6,120)`），
     * 提到根节点时把节点的 `translate(x,y)` 拼在前面（`transform="A B"` = 先 B 后 A），
     * 位置与层级都不变；端口从此各自成对象，点插头只选中插头。
     * 节点组只剩本体 + 框内文字，选中框正好贴在节点边上。
     */
    for (const cell of Array.from(clone.children)) {
      if (!(cell instanceof SVGGElement) || !cell.classList.contains('x6-node')) continue
      const nodeTf = cell.getAttribute('transform') || ''
      const anchor = cell.nextSibling
      for (const port of Array.from(cell.children).filter((el) => el.classList.contains('x6-port'))) {
        const portTf = port.getAttribute('transform') || ''
        const tf = [nodeTf, portTf].filter(Boolean).join(' ')
        if (tf) port.setAttribute('transform', tf)
        else port.removeAttribute('transform')
        clone.insertBefore(port, anchor)
      }
      /**
       * 框外标注同理：插件编号/针位（插件左右）、保险丝容量（符号右侧）、接地编号（符号下方）、
       * 转接符说明（波浪线右侧）都是画在节点框外的 `<text>`。留在节点组里，AI 的选中框会被
       * 这几行字撑宽/撑高（例如对接插件选中框连 `CN08 / IP69` 一起框住）。提出来后它们各自
       * 是独立文本对象，节点组只剩符号本体。
       */
      for (const note of Array.from(cell.querySelectorAll<SVGTextElement>('text.vc-node-note'))) {
        const noteTf = note.getAttribute('transform') || ''
        const tf = [nodeTf, noteTf].filter(Boolean).join(' ')
        if (tf) note.setAttribute('transform', tf)
        clone.insertBefore(note, anchor)
      }
    }
  } else {
    // 兜底：结构变化时退回原行为，至少保证白底存在
    viewport?.insertBefore(background, viewport.firstChild)
  }

  const source = new XMLSerializer().serializeToString(clone)
  return {
    source: `<?xml version="1.0" encoding="UTF-8"?>\n${source}`,
    width,
    height,
  }
}

function downloadBlob(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}

/** 导出画布为 SVG 文件 */
export function exportGraphAsSvg(graph: Graph, fileName = 'circuit-diagram') {
  const result = serializeGraphSvg(graph)
  if (!result) {
    throw new Error('画布尚未就绪，无法导出 SVG')
  }
  downloadBlob(
    new Blob([result.source], { type: 'image/svg+xml;charset=utf-8' }),
    `${fileName}.svg`,
  )
}
