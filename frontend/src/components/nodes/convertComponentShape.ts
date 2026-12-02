import type { Graph } from '@antv/x6'
import { INCOMPLETE_SHAPE } from './register'

const COMPLETE_SHAPE = 'circuit-component'

/**
 * 在 circuit-component（完整节点）与 circuit-component-incomplete（非完整节点）
 * 之间互相转换。只改节点自身的 `shape` 属性，然后手动重挂 Vue 视图；不删节点、不动连线。
 *
 * 为什么改完 shape 还要手动重挂组件：
 * x6-vue-shape 的 VueShapeView 只把 `component` 属性变化映射为重渲染动作
 * （见 node_modules/@antv/x6-vue-shape/es/view.js），改 `shape` 本身不会触发组件
 * 重挂载 —— 必须调 view.renderVueComponent() 才会按新 shape 卸载旧组件、挂新组件。
 *
 * ⚠️ 禁止「同 id 先删后建」换 shape：X6 渲染器异步，旧视图还没卸载时同 id 新节点已建出新
 * 视图，旧视图变成孤儿，新旧两套组件叠在同一节点上渲染（实测：直边矩形底下叠着 S 型断裂边）。
 *
 * @returns 是否成功触发了转换（非目标节点 / 找不到节点时返回 false）
 */
export function convertComponentShape(graph: Graph, cellId: string): boolean {
  const cell = graph.getCellById(cellId)
  if (!cell || typeof (cell as any).isNode !== 'function' || !(cell as any).isNode()) {
    return false
  }
  const node = cell as any
  const current = node.shape as string
  let next: string | null = null
  if (current === COMPLETE_SHAPE) next = INCOMPLETE_SHAPE
  else if (current === INCOMPLETE_SHAPE) next = COMPLETE_SHAPE
  if (!next) return false

  node.setProp('shape', next)

  // 触发 Vue 组件按新 shape 重挂载（连线 / 连接桩 / 位置尺寸全部原地不动）
  const view = graph.findViewByCell(node) as any
  if (view && typeof view.renderVueComponent === 'function') {
    view.renderVueComponent()
  } else {
    console.warn('[circuit] 找不到节点视图或视图不支持重挂载，形状转换可能未生效')
  }
  return true
}
