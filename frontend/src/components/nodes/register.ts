import { register, VueShapeView } from '@antv/x6-vue-shape'
import ComponentNode from './ComponentNode.vue'
import IncompleteComponentNode from './IncompleteComponentNode.vue'
import GroundNode from './GroundNode.vue'
import TerminalNode from './TerminalNode.vue'
import TwistedPairNode from './TwistedPairNode.vue'
import FuseBoxNode from './FuseBoxNode.vue'
import FuseNode from './FuseNode.vue'
import RelayNode from './RelayNode.vue'
import ElementPlugNode from './ElementPlugNode.vue'
import JumpCanNode from './JumpCanNode.vue'
import JumpLinNode from './JumpLinNode.vue'
import HarnessNode from './HarnessNode.vue'
import { HARNESS_WIDTH, harnessHeight, HARNESS_DEFAULT_LABELS } from './harnessPorts'
import { FUSE_RATING_LABELS } from './fuseSymbol'

/**
 * 保险丝额定电流配置。
 * 尺寸即符号本体 14.17×22.68pt → 20×32 单位（等比，几何见 fuseSymbol.ts）；
 * 熔丝色唯一来源是 `fuseSymbol.ts` 的 `FUSE_SPEC`，容量标签唯一来源是
 * `fuseSymbol.ts` 的 `FUSE_RATING_LABELS`（画布/导出的编号容量标注同取这里）。
 * 此处只保留「形状 + 尺寸」的注册清单，容量从共享表按 shape 取，避免两处各写一份漂移。
 */
const FUSE_RATING_SHAPES = [
  'fuse_5a',
  'fuse_7_5a',
  'fuse_10a',
  'fuse_15a',
  'fuse_20a',
  'fuse_25a',
  'fuse_30a',
  'fuse_40a',
  'fuse_large',
] as const

const FUSE_RATINGS = FUSE_RATING_SHAPES.map((shape) => ({
  shape,
  rating: FUSE_RATING_LABELS[shape],
  width: 20,
  height: 32,
}))

export const INCOMPLETE_SHAPE = 'circuit-component-incomplete'

export function registerVueNodes() {
  /**
   * 让「节点 data 变化」也触发 Vue 组件重渲染。
   *
   * x6-vue-shape 3.x 已不再使用注册时的 `effect: ['data']`：视图只把 cell 的
   * `component` 属性变化映射到重渲染动作（见 node_modules/@antv/x6-vue-shape/es/view.js）。
   * 于是 `cell.setData({ name })` 之后画布上的节点名不会刷新——这里显式补上
   * `data → 重渲染` 的动作映射，改名、改线号等所有 data 变更都能即时同步。
   */
  VueShapeView.config({ actions: { data: VueShapeView.action } })

  register({
    shape: 'circuit-component',
    width: 140,
    height: 100,
    component: ComponentNode,
    effect: ['data'],
  })
  // 保险丝盒：灰底长方形框架节点（后端返回，前端渲染，人工可再调整）
  register({
    shape: 'fuse_box',
    width: 200,
    height: 104,
    component: FuseBoxNode,
    effect: ['data'],
  })
  // 各额定电流保险丝（共用 FuseNode 组件，按 shape 自动选择颜色与文字）
  for (const fuse of FUSE_RATINGS) {
    register({
      shape: fuse.shape,
      width: fuse.width,
      height: fuse.height,
      component: FuseNode,
      effect: ['data'],
    })
  }
  // 非完整节点（孔位未标记完整）：外观与 circuit-component 一致，右边框为 S 型曲线
  register({
    shape: INCOMPLETE_SHAPE,
    width: 140,
    height: 100,
    component: IncompleteComponentNode,
    effect: ['data'],
  })
  register({
    shape: 'circuit-ground',
    // 尺寸按《节点高度和宽度》文件：4.869×1.517mm × 4 单位/mm（换算口径见后端 LayoutConstants）
    width: 19.476,
    height: 6.068,
    component: GroundNode,
    effect: ['data'],
  })
  // 绞接点使用原生 X6 circle（8×8 实心圆，按文件 2×2mm 换算），无需注册 Vue 形状
  register({
    shape: 'circuit-terminal',
    width: 11.12,
    height: 27.912,
    component: TerminalNode,
    effect: ['data'],
  })
  register({
    shape: 'circuit-twisted',
    width: 120,
    height: 28,
    component: TwistedPairNode,
    effect: ['data'],
  })
  // 元件插头：对接插件的同族插入本体（几何 elementPlugSymbol.ts，viewBox 7.88×13.99）。
  // 尺寸换算：与对接插件同一 pt→单位比例（外壳同为 7.88pt 宽 → 宽 12），高按 viewBox 等比
  // 12 × 13.99/7.88 ≈ 21.3 → 21（画布刻意放大符号，见 report「尺寸基准」）。
  register({
    shape: 'circuit-element-plug',
    width: 12,
    height: 21,
    component: ElementPlugNode,
    effect: ['data'],
  })
  // 至CAN系统原理图转接符（几何 jumpCanSymbol.ts，viewBox 68.03×8.5）：
  // 尺寸按同一 pt→单位比例 ≈1.5 → 102×13。
  register({
    shape: 'circuit-jump-can',
    width: 102,
    height: 13,
    component: JumpCanNode,
    effect: ['data'],
  })
  // 至LIN系统原理图转接符（几何 jumpLinSymbol.ts，viewBox 15.52×8.7）：
  // 尺寸按同一 pt→单位比例 ≈1.5 → 23×13。
  register({
    shape: 'circuit-jump-lin',
    width: 23,
    height: 13,
    component: JumpLinNode,
    effect: ['data'],
  })
  // 继电器：灰底黑框 + 内框（线圈 + 开关机构 + 器件名），几何见 RelayNode.vue
  // 尺寸按《节点高度和宽度》文件：55.415×19.38mm × 4 单位/mm
  register({
    shape: 'circuit-relay',
    width: 221.66,
    height: 77.52,
    component: RelayNode,
    effect: ['data'],
  })
  // 电源节点（data.type=power，shape 原名 circuit-harness、2026-09-23 改名）：
  // 一并按排的供电回路（常电 30x + 点火 IGx），每根一线、左端标线号，高度随线号数量
  register({
    shape: 'circuit-power',
    width: HARNESS_WIDTH,
    height: harnessHeight(HARNESS_DEFAULT_LABELS.length),
    component: HarnessNode,
    effect: ['data'],
  })
}
