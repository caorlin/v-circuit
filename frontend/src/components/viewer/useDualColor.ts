/**
 * 双色线域：主边 ↔ 副边成对索引、副边同步、线宽口径、改色入口。
 *
 * <p>从 `CircuitDiagramViewer.vue` 拆出（2026-10-15，行为不变）。`graph` 以 getter 注入
 * （viewer 里的 graph 是惰性创建的单例）。
 *
 * <p><b>双色线的构成</b>：与后端 `CircuitLayoutEngine` 一致 —— 双色线 = 主边（外层色，粗）
 * + 副边（内层色，细，直角、无标注），两条边共用同一对端点，因此画面上看到的是
 * 「粗线中间夹一条细色线」。具体粗细取自「标准配置 → 连线」（`resolveWireWidths`，
 * 外径给单色线与双色外层，内径给双色内层）。
 *
 * <p><b>为什么不能现算成对关系</b>：一旦开始拖端点，两条边的端点不再相同、成对判定当场失效，
 * 恰好在最需要同步的时刻匹配不上 —— 所以建图时先登记（`indexDualPairs`），
 * 成对关系随图形生命周期维护（见 `unindexDual`）。
 *
 * <p><b>跨域依赖由调用方注入</b>（避免反向依赖 viewer）：
 *  - `syncEdgeEndTools`：端点手柄同步住在线附着域；
 *  - `isSerialLinkEdge` / `serialLinkColor`：绞接点串联线识别住在串联线域，
 *    线宽口径要用它（串联线走内径）。
 */
import type { Graph } from '@antv/x6'
import { shortenColorLabel } from '@/utils/color-label'
import { resolveWireWidths } from '@/stores/nodeTheme'

export interface DualColorDeps {
  syncEdgeEndTools: (edge: any) => void
  isSerialLinkEdge: (edge: any) => boolean
  /** 后端出图 JSON 里绞接点串联线的颜色（惰性取，调用方可能是尚未初始化的 const） */
  serialLinkColor: () => string
  /** 连线上颜色标注的原文表（Edge → 各 label 原始文本），由 viewer 持有 */
  getRawLabelTexts: () => WeakMap<object, string[]>
}

/** 颜色标注里的颜色段与线径段拆开，改色时只替换颜色段 */
function parseWireLabel(text: string): { outerName: string; innerName: string; area: string } {
  const raw = String(text ?? '').trim()
  if (!raw) return { outerName: '', innerName: '', area: '' }
  const space = raw.search(/\s/)
  const colorPart = space < 0 ? raw : raw.slice(0, space)
  const area = space < 0 ? '' : raw.slice(space + 1).trim()
  const slash = colorPart.indexOf('/')
  if (slash < 0) return { outerName: colorPart.trim(), innerName: '', area }
  return {
    outerName: colorPart.slice(0, slash).trim(),
    innerName: colorPart.slice(slash + 1).trim(),
    area,
  }
}

/** 反向拼装标注文本：双色「外层/内层 线径」，单色「外层 线径」 */
function buildWireLabel(outerName: string, innerName: string, area: string): string {
  const color = innerName ? `${outerName}/${innerName}` : outerName
  return area ? `${color} ${area}`.trim() : color
}

export function useDualColor(getGraph: () => Graph | null, deps: DualColorDeps) {
  /**
   * 主边在「变成双色线」之前的线宽，降回单色时用来复原。
   */
  const mainWidthBeforeDual = new WeakMap<object, number>()

  /** 颜色标注原文（优先取 save 用原文表，回落到 label 上的展示文本） */
  function labelTextOf(edge: any): string {
    const raw = deps.getRawLabelTexts().get(edge)?.[0]
    if (raw) return String(raw)
    return String(edge?.getLabels?.()[0]?.attrs?.label?.text ?? '')
  }

  /**
   * 标注是否「外层/内层」形式（双色线的语义判据）。
   *
   * 后端 `WireStyleResolver` 的双色标注写作 `粉色/蓝色 0.35`，单色写作 `蓝色 0.35`、
   * 或只有线径 `0.35` —— 有分隔符就说明这条边代表一条**双色线**。
   */
  function hasDualLabel(edge: any): boolean {
    return /[/\\|、,，]/.test(labelTextOf(edge))
  }

  /**
   * 找出与 `edge` 成对的另一条导线（双色线的主边 + 副边）。
   *
   * 后端出图时双色线输出两条端点完全相同的边：带标注的（外层色、粗）与不带标注的（内层色、细）。
   *
   * 判据分两级：
   * 1. **语义**：带标注那条的标注是「外层/内层」形式 → 必是双色线的主边，副边就是那条无标注的；
   * 2. **兜底**：标注看不出双色（历史数据只有线径）时，按「副边比主边细」判定。
   *
   * ⚠️ 不能只留第 2 级：主/副边一旦同宽或被写反（早期版本、或外部工具改过 JSON），
   * 宽度比较就判不出对 —— 副边先于主边被处理时，两条都会按外径 3pt 画，
   * 内层色整条盖住外层色，看上去是一条单色线（实测写反时主副都变成 4.2333）。
   */
  function dualPairFor(edge: any): { main: any; sub: any } | null {
    const graph = getGraph()
    if (!graph || edge?.isEdge?.() !== true) return null
    const s = edge.getSource() as any
    const t = edge.getTarget() as any
    if (!s?.cell || !t?.cell) return null

    const mates = graph.getEdges().filter((e: any) => {
      if (e.id === edge.id) return false
      if ((e.getData?.() || {}).isHarness === true) return false
      const es = e.getSource() as any
      const et = e.getTarget() as any
      return (
        es?.cell === s.cell &&
        (es.port ?? null) === (s.port ?? null) &&
        et?.cell === t.cell &&
        (et.port ?? null) === (t.port ?? null)
      )
    })
    const group = [edge, ...mates]
    if (group.length !== 2) return null

    const labeled = group.filter((e) => (e.getLabels?.() || []).length > 0)
    const bare = group.filter((e) => (e.getLabels?.() || []).length === 0)
    if (labeled.length !== 1 || bare.length !== 1) return null

    const labeledWidth = Number(labeled[0]!.attr('line/strokeWidth')) || 0
    const bareWidth = Number(bare[0]!.attr('line/strokeWidth')) || 0
    // 标注已明示双色（A/B）→ 不再要求「副边更细」：同宽/写反的数据也能把内外层认回来
    if (!hasDualLabel(labeled[0]) && !(bareWidth < labeledWidth)) return null

    return { main: labeled[0], sub: bare[0] }
  }

  /* ============ 双色线成对索引（主边 ↔ 副边，交互上当作一个整体） ============ */

  /**
   * 双色线由「主边 + 副边」两条共端点的 X6 边组成，但交互上必须当一个图元：
   * 副边不挂端点手柄、不可单独拖动/选中（见 interacting.edgeMovable 与 Selection.filter），
   * 主边的端点/折点/路由一变、副边立刻照抄（syncDualSubFrom）。
   *
   * 为什么不能用 dualPairFor 现算：一旦开始拖端点，两条边的端点不再相同、成对判定当场失效，
   * 恰好在最需要同步的时刻匹配不上 —— 所以建图时先登记，成对关系随图形生命周期维护。
   */
  const dualSubIndex = new WeakMap<object, any>()
  const dualMainIndex = new WeakMap<object, any>()

  function indexDualPair(main: any, sub: any) {
    dualSubIndex.set(main, sub)
    dualMainIndex.set(sub, main)
  }

  /** 清掉某 cell 参与的双色线成对关系（删主边/副边、换色降回单色时调用） */
  function unindexDual(cell: any) {
    const sub = dualSubIndex.get(cell)
    if (sub) {
      dualMainIndex.delete(sub)
      dualSubIndex.delete(cell)
    }
    const main = dualMainIndex.get(cell)
    if (main) {
      dualSubIndex.delete(main)
      dualMainIndex.delete(cell)
    }
  }

  /** 是否为双色线副边（内层色细线） */
  function isDualSubEdge(edge: any): boolean {
    return edge != null && dualMainIndex.has(edge)
  }

  /** 两条边是否属于同一条双色线（主边/副边任意组合，含 a === b） */
  function isSameDualPair(a: any, b: any): boolean {
    if (!a || !b) return false
    if (a === b) return true
    return (
      dualSubIndex.get(a) === b ||
      dualSubIndex.get(b) === a ||
      dualMainIndex.get(a) === b ||
      dualMainIndex.get(b) === a
    )
  }

  /**
   * 端点吸附到双色线副边上时改接到主边：副边只是内层色线，外部连线一律只认主边
   * （否则外部导线会挂在副边上 —— 双色线降回单色删掉副边时它就悬空了）。
   */
  function retargetAttachToPairMain(edge: any, type: 'source' | 'target') {
    const graph = getGraph()
    const term = (edge as any)?.[type]
    const cell = term?.cell && graph ? graph.getCellById(String(term.cell)) : null
    const main = cell ? dualMainIndex.get(cell) : null
    // 双色线自己那对主/副边互指不在这里处理（防自引用，见 syncDualSubFrom 护栏）；
    // 只有「外部导线吸到副边上」才改接主边
    if (!main || isSameDualPair(edge, main)) return
    const setter = type === 'source' ? 'setSource' : 'setTarget'
    ;(edge as any)[setter]({ ...term, cell: main.id })
  }

  /** 建图完成后登记全部双色线成对关系（判定仍走 dualPairFor，宽度/标签口径不变） */
  function indexDualPairs() {
    const graph = getGraph()
    if (!graph) return
    for (const edge of graph.getEdges() as any[]) {
      if (dualMainIndex.has(edge)) continue
      const pair = dualPairFor(edge)
      if (pair && pair.main === edge) {
        indexDualPair(pair.main, pair.sub)
        // 建图时索引还没建立，副边可能已挂上端点手柄 —— 补一次同步把手柄摘掉
        deps.syncEdgeEndTools(pair.sub)
      }
    }
    // 索引齐了：把（历史数据里）已挂在副边上的外部端点统一改接主边
    for (const edge of graph.getEdges() as any[]) {
      if (isDualSubEdge(edge)) continue
      retargetAttachToPairMain(edge, 'source')
      retargetAttachToPairMain(edge, 'target')
    }
  }

  /**
   * 主边的端点 / 折点 / 路由变化后照抄给副边，保证两条边始终逐点重合。
   * 副边自己触发的事件（setter 的回声）会进到本函数并被自然挡住：副边不是任何边的主边。
   */
  function syncDualSubFrom(main: any) {
    const graph = getGraph()
    const sub = dualSubIndex.get(main)
    if (!sub || !graph || !graph.getCellById(String(sub.id))) return
    // 自引用护栏：主边端点若指向这对双色线自己（历史坏数据），照抄给副边会让副边端点指向
    // 它自己、路径退化消失 —— 跳过该项，保持副边原值。
    const refersToPair = (term: any) => {
      const c = term?.cell
      return !!c && (c === sub.id || c === main.id)
    }
    const clone = (term: any) => (term && typeof term === 'object' ? { ...term } : term)
    const source = main.getSource()
    if (!refersToPair(source)) sub.setSource(clone(source))
    const target = main.getTarget()
    if (!refersToPair(target)) sub.setTarget(clone(target))
    const vertices = typeof main.getVertices === 'function' ? main.getVertices() : []
    sub.setVertices(Array.isArray(vertices) ? vertices.map((p: any) => ({ ...p })) : [])
    const router = typeof main.getRouter === 'function' ? main.getRouter() : null
    if (router) sub.setRouter({ ...router })
  }

  /**
   * 按「标准配置 → 连线」的外径/内径重算画布全部连线的线宽 —— 线宽口径的唯一落点：
   *
   * | 导线 | 外径 | 内径 |
   * |---|---|---|
   * | 单色线 | 外径（标准 3pt） | — |
   * | 多色（双色）线 | 外层色 = 外径（3pt） | 内层色 = 内径（0.8pt） |
   * | 白线 | 黑衬底 = 外径（3pt） | 白本体 = 2pt（{@link WHITE_WIRE_INNER_PT}） |
   * | 绞接点串联线 | — | 内径（0.8pt） |
   *
   * 存图的 `strokeWidth` 一律不采信：历史 JSON 里存的是「设计图例单位」（3 / 0.8），
   * 与画布单位（1 单位 = 0.25mm）不同源，按 pt 口径统一覆盖才不会一半 2.13pt、一半 3pt。
   * 线束横线有自己的口径，不参与。
   * 必须在成对判定之后调用 —— 判定要看后端原始线宽，先改宽度会把内外层认错。
   */
  function applyStandardWireWidths() {
    const graph = getGraph()
    if (!graph) return
    const { outer, inner, whiteInner } = resolveWireWidths()
    const handled = new Set<string>()
    /**
     * 白线（标准 1.2.1(1)）：本体 2pt 白 + 3pt 黑衬底。
     *
     * <p>画布上一条边只有「命中层（wrap）+ 可见线（line）」两条 path，没有第三条可放衬底，
     * 所以把 **wrap 借来当黑衬底**：它是 markup 里先画的那条（在下），把它从
     * `transparent/10` 改成 `#000/外径`，`line` 收成 2pt 白，视觉就是「白芯压黑边」。
     *
     * <p>代价：白线的可点击区域从 10 单位缩到外径（3pt≈4.2 单位）—— 白线本来就少，
     * 换来的是画布与导出一致的标准观感。改回彩色时必须把 wrap 复位，否则会留下一条黑边。
     */
    const WHITE_STROKES = new Set(['#ffffff', '#fff', 'white'])
    const isWhiteStroke = (hex: string) => WHITE_STROKES.has(hex.trim().toLowerCase())
    const applyWhiteBacking = (edge: any, white: boolean) => {
      if (white) {
        edge.attr('line/strokeWidth', whiteInner)
        edge.attr('wrap/stroke', '#000000')
        edge.attr('wrap/strokeWidth', outer)
      } else {
        // 复位命中层（默认样式：透明、10 单位宽，保证细线也好点中）
        edge.attr('wrap/stroke', 'transparent')
        edge.attr('wrap/strokeWidth', 10)
      }
    }
    for (const edge of graph.getEdges() as any[]) {
      if (handled.has(edge.id)) continue
      handled.add(edge.id)
      const data = edge.getData?.() || {}
      const stroke = String(edge.attr('line/stroke') ?? '').toLowerCase()
      if (data.isHarness === true) continue
      // 绞接点相互连接的导线（串联线）：与双色线内径同宽（可见性靠抬层保证，不靠加粗）。
      // 按端点结构识别（见 isSerialLinkEdge），灰色仅作兜底 —— 后端下发的黑色
      // 普通导线（无颜色标注）不能按 #000000 认，否则线宽会被误改成内径。
      if (stroke === deps.serialLinkColor() || deps.isSerialLinkEdge(edge)) {
        edge.attr('line/strokeWidth', inner)
        applyWhiteBacking(edge, false)
        continue
      }
      const pair = dualPairFor(edge)
      if (pair) {
        handled.add(pair.main.id)
        handled.add(pair.sub.id)
        const mainWhite = isWhiteStroke(String(pair.main.attr('line/stroke') ?? ''))
        applyWhiteBacking(pair.main, mainWhite)
        if (!mainWhite) pair.main.attr('line/strokeWidth', outer)
        pair.sub.attr('line/strokeWidth', inner)
        applyWhiteBacking(pair.sub, false)
      } else {
        const white = isWhiteStroke(stroke)
        applyWhiteBacking(edge, white)
        if (!white) edge.attr('line/strokeWidth', outer)
      }
    }
  }

  /** 选中的导线当前的线色信息（外层 / 内层 / 标注原文） */
  function getWireColorInfo(edgeId: string) {
    const graph = getGraph()
    if (!graph || !edgeId) return null
    const edge = graph.getCellById(edgeId) as any
    if (!edge || edge.isEdge?.() !== true) return null

    const data = edge.getData() || {}
    // 线束横线：标注是线号，只有一层线色
    if (data.isHarness === true) {
      return {
        edgeId: edge.id,
        isHarness: true,
        mainEdgeId: edge.id,
        subEdgeId: null as string | null,
        outerHex: String(edge.attr('line/stroke') || '#333333'),
        outerName: '',
        area: '',
      }
    }

    const pair = dualPairFor(edge)
    const main = pair?.main ?? edge
    const sub = pair?.sub ?? null
    const mainData = main.getData() || {}
    const rawLabelTexts = deps.getRawLabelTexts()
    const raw = rawLabelTexts.get(main)?.[0]
    const labelText = raw ?? String(main.getLabels?.()[0]?.attrs?.label?.text ?? '')
    const parsed = parseWireLabel(labelText)

    return {
      edgeId: edge.id,
      isHarness: false,
      mainEdgeId: main.id,
      subEdgeId: sub?.id ?? null,
      outerHex: String(main.attr('line/stroke') || '#333333'),
      outerName: parsed.outerName || String(mainData.color ?? ''),
      innerHex: sub ? String(sub.attr('line/stroke') || '') : '',
      innerName: sub ? parsed.innerName : '',
      area: parsed.area,
    }
  }

  /** 新建双色线副边（内层色细线，直角、无标注），几何与后端出图一致；随即登记成对索引 */
  function createDualSubEdge(main: any, innerHex: string) {
    const graph = getGraph()
    if (!graph) return null
    const sub = graph.addEdge({
      source: main.getSource(),
      target: main.getTarget(),
      router: main.getRouter() || { name: 'orth' },
      connector: { name: 'normal' },
      attrs: {
        line: { stroke: innerHex, strokeWidth: resolveWireWidths().inner, targetMarker: null },
      },
      data: {},
    }) as any
    indexDualPair(main, sub)
    return sub
  }

  /**
   * 调整导线颜色（画布就地修改，随 diagram JSON 一起保存）。
   *
   * - `outer`：外层（主色）。写主边的 `attrs.line.stroke`，并替换颜色标注的外层名；
   * - `inner`：内层（辅色）。写副边的 `attrs.line.stroke` 并替换标注的内层名；
   *   传 `null` 表示取消内层色（删除副边、主线恢复单色线宽、标注变回单色）；
   *   原本是单色线时会给它补一条副边，从而变成双色线；
   * - 标注按「外层名/内层名 线径」重拼，线径部分原样保留；
   * - 保存用的原文（`rawLabelTexts`）同步更新，否则保存时会被旧标注覆盖回去；
   * - 线束横线的文字是**线号**不是颜色，只改线色、不动文字，也不生成副边。
   *
   * 返回是否更新成功（cell 不存在或不是导线时为 false）。
   */
  function updateWireColors(
    edgeId: string,
    payload: {
      outer?: { hex?: string; name?: string; code?: string }
      inner?: { hex?: string; name?: string; code?: string } | null
    },
  ): boolean {
    const graph = getGraph()
    if (!graph || !edgeId) return false
    const info = getWireColorInfo(edgeId)
    if (!info) return false

    const edge = graph.getCellById(edgeId) as any
    const pair = info.isHarness ? null : dualPairFor(edge)
    const main = pair?.main ?? edge
    let sub = pair?.sub ?? null
    const isHarness = info.isHarness

    let outerName = info.outerName
    let innerName = info.innerName ?? ''

    // 1) 外层色 → 主线
    const outerHex = String(payload.outer?.hex ?? '').trim()
    if (outerHex) main.attr('line/stroke', outerHex)
    if (payload.outer?.name) outerName = payload.outer.name

    // 2) 内层色 → 副线
    const wire = resolveWireWidths()
    if (payload.inner === null && !isHarness) {
      if (sub) {
        // 挂在副边上的 T 形分支改接到主边：副边即将被删，否则分支会悬在一个已不存在的 cell 上
        graph.getEdges().forEach((e: any) => {
          for (const type of ['source', 'target'] as const) {
            const term = e[type] as any
            if (term && String(term.cell ?? '') === String(sub.id)) {
              const setter = type === 'source' ? 'setSource' : 'setTarget'
              e[setter]({ ...term, cell: main.id })
            }
          }
        })
        graph.removeCell(sub)
        sub = null
      }
      main.attr('line/strokeWidth', mainWidthBeforeDual.get(main) ?? wire.outer)
      innerName = ''
    } else if (payload.inner?.hex) {
      const innerHex = String(payload.inner.hex)
      if (!sub) {
        mainWidthBeforeDual.set(main, Number(main.attr('line/strokeWidth')) || wire.outer)
        sub = createDualSubEdge(main, innerHex)
      } else {
        sub.attr('line/stroke', innerHex)
      }
      if (sub) {
        const base = (mainWidthBeforeDual.get(main) ?? Number(main.attr('line/strokeWidth'))) || 0
        // 副边要看得见：主线至少不细于标准外径
        main.attr('line/strokeWidth', Math.max(wire.outer, base))
      }
      if (payload.inner.name) innerName = payload.inner.name
    }

    // 3) 记录到 data（线色名/色码/内层色），便于面板回显与后续保存
    const data: Record<string, any> = { ...main.getData() }
    if (outerHex) {
      data.cssHex = outerHex
      if (payload.outer?.name) data.color = payload.outer.name
      if (payload.outer?.code) data.colorCode = payload.outer.code
    }
    if (payload.inner && payload.inner.hex) {
      data.isDual = true
      data.innerHex = String(payload.inner.hex)
      if (payload.inner?.name) data.innerColor = payload.inner.name
      if (payload.inner?.code) data.innerColorCode = payload.inner.code
    } else if (payload.inner === null) {
      delete data.isDual
      delete data.innerHex
      delete data.innerColor
      delete data.innerColorCode
    }
    main.setData(data, { overwrite: true })

    // 4) 颜色标注：线束横线的文字是线号，不参与
    if (!isHarness) {
      const rawLabelTexts = deps.getRawLabelTexts()
      const text = buildWireLabel(outerName, innerName, info.area ?? '')
      const labels = main.getLabels() || []
      if (labels.length) {
        main.setLabels([
          {
            ...labels[0],
            attrs: { ...labels[0].attrs, label: { ...labels[0].attrs?.label, text: shortenColorLabel(text) } },
          },
          ...labels.slice(1),
        ])
        const raw = rawLabelTexts.get(main)
        if (raw?.length) raw[0] = text
      } else if (text) {
        // 原本没有颜色标注的导线（如手绘导线）：补一条标注，画布上立刻能看到颜色名。
        // 位置与 addX6Edge 同口径：distance 0.5（线中点）+ offset 0（压在线上，标准 1.11）。
        main.setLabels([
          {
            attrs: {
              label: {
                text: shortenColorLabel(text),
                fontSize: 10,
                // 与 addX6Edge 同口径：压线可读性优先，弥合画布/导出字色差距
                fill: '#555555',
                paintOrder: 'stroke',
                stroke: '#ffffff',
                strokeWidth: 2.6,
                strokeLinejoin: 'round',
              },
            },
            position: { distance: 0.5, offset: 0 },
          },
        ])
        rawLabelTexts.set(main, [text])
      }
    }

    // 改色后重算线宽：白线要换成「2pt 白 + 3pt 黑衬底（借 wrap 层）」，改回彩色要复位 wrap
    applyStandardWireWidths()

    return true
  }

  /** 取某 cell 的双色线对边（主边↔副边任一方向），用于删除时整对一起删 */
  function dualCounterpartOf(cell: any): any {
    return dualSubIndex.get(cell) ?? dualMainIndex.get(cell) ?? null
  }

  /** 取某 cell 作为副边时的主边（点击内层线要把选中落到主边上） */
  function dualMainEdgeOf(cell: any): any {
    return dualMainIndex.get(cell) ?? null
  }

  return {
    parseWireLabel,
    buildWireLabel,
    isDualSubEdge,
    isSameDualPair,
    retargetAttachToPairMain,
    indexDualPairs,
    syncDualSubFrom,
    applyStandardWireWidths,
    getWireColorInfo,
    updateWireColors,
    dualCounterpartOf,
    dualMainEdgeOf,
    unindexDual,
  }
}
