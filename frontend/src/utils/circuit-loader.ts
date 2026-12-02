/**
 * 电路图数据转换
 * 移植自 circuit-editor：将后端原始连接数据转换为前端节点 + 边结构
 */

export interface CircuitNode {
  id: string
  type: 'COMPONENT' | 'CONNECTOR' | 'GROUND' | 'TERMINAL'
  name: string
  componentNumber: string
  pinNumber: string
  color: string
  wireGauge: number
  incomplete?: boolean
  x: number
  y: number
}

export interface CircuitEdge {
  id: string
  source: string
  target: string
  wireNumber: string
  color: string
  isDual: boolean
  outerColor: string
  innerColor: string
  wireGauge: number
}

interface RawConnection {
  harnessType?: string
  drawingNumber?: string
  componentNumber: string
  componentName: string
  pinNumber: string
  wireNumber: string
  color?: string
  wireGauge?: number
  destination?: string
  type?: 'COMPONENT' | 'CONNECTOR' | 'GROUND' | 'TERMINAL'
}

/** 将后端原始连接数据转换为节点 + 边 */
export function transformCircuitData(raw: RawConnection[]): {
  nodes: CircuitNode[]
  edges: CircuitEdge[]
} {
  const nodeMap = new Map<string, CircuitNode>()
  const edges: CircuitEdge[] = []

  // 1. 注册所有节点（按 元件编号_引脚号 去重）
  for (const conn of raw) {
    const nodeId = `${conn.componentNumber}_${conn.pinNumber}`
    if (!nodeMap.has(nodeId)) {
      nodeMap.set(nodeId, {
        id: nodeId,
        type: conn.type ?? 'COMPONENT',
        name: conn.componentName ?? '',
        componentNumber: conn.componentNumber,
        pinNumber: conn.pinNumber,
        color: conn.color ?? '',
        wireGauge: conn.wireGauge ?? 0,
        x: 0,
        y: 0,
      })
    }
  }

  // 2. 按线号分组建边
  const byWire = new Map<string, RawConnection[]>()
  for (const conn of raw) {
    if (!conn.wireNumber) {
      continue
    }
    if (!byWire.has(conn.wireNumber)) {
      byWire.set(conn.wireNumber, [])
    }
    byWire.get(conn.wireNumber)!.push(conn)
  }

  for (const [, endpoints] of byWire) {
    const a = endpoints[0]
    const b = endpoints[1]
    if (endpoints.length === 2 && a && b) {
      const colorDesc = a.color || b.color || 'black'
      const isDual = isDualColor(colorDesc)
      edges.push({
        id: `${a.wireNumber}_${a.componentNumber}_${b.componentNumber}`,
        source: `${a.componentNumber}_${a.pinNumber}`,
        target: `${b.componentNumber}_${b.pinNumber}`,
        wireNumber: a.wireNumber,
        color: colorDesc,
        isDual,
        outerColor: resolveOuterColor(colorDesc),
        innerColor: resolveInnerColor(colorDesc),
        wireGauge: a.wireGauge || b.wireGauge || 0,
      })
    }
  }

  return { nodes: Array.from(nodeMap.values()), edges }
}

/**
 * 双色线判定。
 *
 * <p>旧实现是 {@code color.includes('白') || (color.includes('黑') && color.length > 1)}，
 * 只能认「红白」「红黑」这类含白/黑的组合，`绿/棕`、`红/蓝`、`黄-绿` 全被误判成单色。
 * <p>改为两种形态都认：带分隔符（Y/L、红/蓝、黄-绿）与无分隔符的双基色拼接（红白、绿棕）。
 * 整串本身就是单个基色名（如「浅绿」）时判为单色。
 */
function isDualColor(color: string): boolean {
  if (!color) return false
  const key = color.trim()
  if (!key) return false
  if (splitColorSegments(key).length >= 2) return true
  return splitConcatColor(key) !== null
}

/** 双色分隔符：与后端 {@code WireColorResolver} 的分隔符集合对齐 */
const DUAL_SEPARATOR_PATTERN = /[/\\|,\-、，\s]/

/** 按分隔符切段，去掉空白与空段 */
function splitColorSegments(color: string): string[] {
  return color
    .split(DUAL_SEPARATOR_PATTERN)
    .map((s) => s.trim())
    .filter((s) => s.length > 0)
}

/** 基色名。长词必须排在前面，否则「浅绿」会被当成「绿」 */
const COLOR_NAMES = ['浅绿', '天蓝', '红', '黑', '绿', '蓝', '白', '黄', '棕', '灰', '橙', '紫', '粉']

/**
 * 无分隔符的双基色拼接（如「红白」「绿棕」）→ [外层名, 内层名]。
 * 整串本身就是一个基色名时返回 null（「浅绿」是单色，不是「浅 + 绿」）。
 */
function splitConcatColor(color: string): [string, string] | null {
  for (const first of COLOR_NAMES) {
    if (!color.startsWith(first)) continue
    const rest = color.slice(first.length)
    if (rest.length > 0 && COLOR_NAMES.includes(rest)) {
      return [first, rest]
    }
  }
  return null
}

/**
 * 线色名 → 色值。
 *
 * <p>口径与后端 {@code WireStyleResolver} 内置表 / 数据库字典 {@code dict_wire_color} 保持一致
 * （统一为 #CC 系）。橙/紫/浅绿/天蓝/粉前端原本没有对应项，沿用后端现值。
 * <p>末尾几个双色组合键是历史遗留（「红白」= 外层红），保留以免回归。
 * <p>「白」取**真白 #FFFFFF**（标准 1.2.1(1) 要求白线本体 2pt 压在其下 3pt 黑衬底之上；
 * 旧值 #CCCCCC 在 #f4f7fc 画布底上几乎看不见）。相关白线衬底逻辑见 CircuitDiagramViewer。
 */
const OUTER_COLOR_MAP: Record<string, string> = {
  红: '#CC0000',
  黑: '#000000',
  绿: '#00CC00',
  蓝: '#0033CC',
  白: '#FFFFFF',
  白色: '#FFFFFF',
  W: '#FFFFFF',
  w: '#FFFFFF',
  黄: '#CCCC00',
  棕: '#8B4513',
  灰: '#888888',
  橙: '#FF8800',
  紫: '#9932CC',
  浅绿: '#90EE90',
  天蓝: '#87CEEB',
  粉: '#FF69B4',
  红白: '#CC0000',
  绿白: '#00CC00',
  蓝白: '#0033CC',
  红黑: '#CC0000',
  棕白: '#8B4513',
}

/** 白线色值（真白）：白线本体 2pt + 黑衬底 3pt 的判据基准，画布与导出共用 */
export const WHITE_WIRE_COLOR = '#FFFFFF'

/** 未识别线色的兜底色，与后端 {@code UNKNOWN_CSS} 一致 */
const UNKNOWN_COLOR = '#333333'

/**
 * 取外层色：直接命中 → 带分隔符取第一段 → 双基色拼接取第一个 → 兜底。
 */
export function resolveOuterColor(color: string): string {
  if (!color) return UNKNOWN_COLOR
  const key = color.trim()
  if (OUTER_COLOR_MAP[key]) return OUTER_COLOR_MAP[key]
  const segs = splitColorSegments(key)
  if (segs.length >= 2) return OUTER_COLOR_MAP[segs[0] ?? ''] ?? UNKNOWN_COLOR
  const concat = splitConcatColor(key)
  if (concat) return OUTER_COLOR_MAP[concat[0]] ?? UNKNOWN_COLOR
  return OUTER_COLOR_MAP[key] ?? UNKNOWN_COLOR
}

/**
 * 取内层色（双色线的辅色）；单色线返回空串。
 *
 * <p>此前这里被写死成 {@code '#FFFFFF'}，双色线的内层色信息实际是错的。
 */
export function resolveInnerColor(color: string): string {
  if (!isDualColor(color)) return ''
  const key = color.trim()
  const segs = splitColorSegments(key)
  if (segs.length >= 2) return OUTER_COLOR_MAP[segs[1] ?? ''] ?? UNKNOWN_COLOR
  const concat = splitConcatColor(key)
  if (concat) return OUTER_COLOR_MAP[concat[1]] ?? UNKNOWN_COLOR
  return UNKNOWN_COLOR
}
