/**
 * 电源图元（`circuit-power`，原名 `circuit-harness`）的连接桩定义。
 *
 * 线束 = 一束并排的导线（每根一根横线，左端标线号）。因此连接桩按「每根线 × 左右两端」生成：
 * 第 i 根（共 n 根）的桩位在 y = (i + 0.5) / n 处，左端 x=0%、右端 x=100%。
 *
 * 坐标为**百分比**：X6 的 absolute 布局按 normalizePercentage 换算，
 * 节点缩放时连接桩自动跟随，无需在 resize 时重算。
 * 这与 `HarnessNode.vue` 用 flex 等分行高保持一致（第 i 行中心恰在 (i+0.5)/n）。
 */

/** 单根导线行高（px）：节点默认高度 = 行高 × 线数 */
export const HARNESS_ROW_H = 18

/** 线束默认宽度（px） */
export const HARNESS_WIDTH = 320

/** 连接桩分组名：绝对百分比定位，不显示编号文字（线号画在符号内部） */
export const HARNESS_PORT_GROUP_NAME = 'harnessPort'

/** 新增线束时的默认线号（与设计稿一致：电源 + 点火回路） */
export const HARNESS_DEFAULT_LABELS = ['30A', '30B', '30C', 'IG1', 'IG2', 'IG3']

/** 计算第 index 根线、side 侧的桩位（百分比） */
export function harnessAnchor(index: number, count: number, side: 'left' | 'right') {
  const n = count > 0 ? count : 1
  const y = ((index + 0.5) / n) * 100
  return { x: side === 'left' ? '0%' : '100%', y: `${y}%` }
}

/**
 * 生成线束连接桩分组（markup / 标签样式由调用方传入，与各自现有端口样式保持一致）。
 *
 * ⚠️ 端口圆点必须 `pointer-events: none` —— 它只做**连线吸附磁铁**，不做命中测试。
 *
 * X6 的 `NodeView.updateClassName` 用 `target.hasAttribute('magnet')`（**值为 'false'
 * 也算**）判断「按下的地方是不是磁铁」，是则走 `onMagnetMouseDown → startMagnetDragging`，
 * 而 `startMagnetDragging` 第一句就是 `e.stopPropagation()` —— 节点永远收不到
 * `node:mousedown`，**整块拖不动**。
 *
 * 电源节点左右两端各有一列 r=2.5 的圆点，用户想整体移动时很容易按到边缘这些圆点上，
 * 结果拖出来一条新导线、节点原地不动（用户反馈：「拖电源变成了拖导线」）。
 * 让指针事件穿透到节点本体后，整块区域都能拖动。
 *
 * 吸附不受影响：`snapArrowhead` 是用 `querySelectorAll('[magnet]')` +
 * `getBBoxOfElement()` 取几何来算距离的，**不依赖命中测试**，所以导线仍然能连到这些端口上。
 * 代价：不能再从电源端口拖出新导线（只能作为连线目标）。
 */
export function createHarnessPortGroup(markup: any[], labelAttrs: Record<string, any>) {
  return {
    position: 'absolute',
    markup,
    attrs: {
      circle: {
        r: 2.5,
        magnet: true,
        stroke: '#8aa2c8',
        strokeWidth: 1.2,
        fill: 'transparent',
        pointerEvents: 'none',
      },
      label: { ...labelAttrs, text: '' },
      defLabel: { ...labelAttrs, text: '' },
    },
  }
}

/** 默认连接桩列表：每根线左右各一个（id 形如 L1/R1），位置落在该行线的两端 */
export function buildHarnessPortItems(labels: string[]) {
  const list = labels && labels.length ? labels : ['']
  const items: Array<Record<string, any>> = []
  list.forEach((_, i) => {
    items.push({ id: `L${i + 1}`, group: HARNESS_PORT_GROUP_NAME, args: harnessAnchor(i, list.length, 'left') })
    items.push({ id: `R${i + 1}`, group: HARNESS_PORT_GROUP_NAME, args: harnessAnchor(i, list.length, 'right') })
  })
  return items
}

/** 由线号数量计算节点高度 */
export function harnessHeight(labelCount: number) {
  const n = labelCount > 0 ? labelCount : 1
  return HARNESS_ROW_H * n
}
