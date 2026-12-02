/**
 * 继电器（`circuit-relay`）连接桩定义 —— 查看态（后端数据渲染）与编辑态（调色板拖拽新增）共用一份，
 * 避免两边各写一套而漂移。
 *
 * 连接桩固定落在「引脚引线 × 外层边框」的交汇点。符号几何见 `relaySymbol.ts`
 * （viewBox 158.08×55.93，外框描边中线在 x=0.5 / 157.58、y=0.5 / 55.43）：
 * - 上边框：85 → x37.3、30 → x91.17
 * - 下边框：86 → x37.19、87 → x81.17
 * 87a（x97.34）的引线止于 y=51.29、与外框中线 55.43 之间留约 4pt 缺口（规范特征，勿接回外框），
 * 没有交点，故不生成连接桩。
 *
 * 坐标为**百分比**（相对节点宽高）：X6 的 absolute 布局会按 normalizePercentage 换算，
 * 0~1 数字与 'x%' 字符串都支持；节点缩放时连接桩自动跟随，无需在 resize 时重算。
 */

/** 连接桩分组名：绝对百分比定位、不显示编号文字（引脚号已画在符号内部） */
export const RELAY_PORT_GROUP_NAME = 'relayPort'

/** 引脚号 → 连接桩锚点（相对节点的百分比坐标，注释为 viewBox 原始值） */
export const RELAY_PIN_ANCHORS: Record<string, { x: string; y: string }> = {
  '85': { x: '23.60%', y: '0.89%' }, // 37.30/158.08,  0.5/55.93
  '30': { x: '57.67%', y: '0.89%' }, // 91.17/158.08,  0.5/55.93
  '86': { x: '23.53%', y: '99.11%' }, // 37.19/158.08, 55.43/55.93
  '87': { x: '51.35%', y: '99.11%' }, // 81.17/158.08, 55.43/55.93
}

/** 引脚顺序（先上排后下排）：新增继电器时按此生成连接桩，也是补齐缺失引脚时的顺序 */
export const RELAY_PIN_ORDER = ['85', '30', '86', '87']

/**
 * 各侧引脚顺序。后端下发的端口若未用引脚号作 id（历史数据为 "1"/"2"），
 * 按端口声明的方向依次落到该侧尚空的交点上，保证位置仍固定在符号上。
 */
export const RELAY_PINS_BY_SIDE: Record<string, string[]> = {
  top: ['85', '30'],
  bottom: ['86', '87'],
}

/** 生成继电器连接桩分组（markup / 标签样式由调用方传入，与各自现有端口样式保持一致） */
export function createRelayPortGroup(markup: any[], labelAttrs: Record<string, any>) {
  return {
    position: 'absolute',
    markup,
    attrs: {
      circle: { r: 2.5, magnet: true, stroke: '#8aa2c8', strokeWidth: 1.2, fill: 'transparent' },
      label: { ...labelAttrs, text: '' },
      defLabel: { ...labelAttrs, text: '' },
    },
  }
}

/** 默认连接桩列表：按 `RELAY_PIN_ORDER` 生成，位置固定在引线 × 外框的交点 */
export function buildRelayPortItems() {
  return RELAY_PIN_ORDER.map((pin) => ({
    id: pin,
    group: RELAY_PORT_GROUP_NAME,
    args: RELAY_PIN_ANCHORS[pin],
  }))
}
