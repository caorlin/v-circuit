/**
 * 模块框 mini 插头的「缩放钉桩」域。
 *
 * <p>需求（2026-10-20 用户原话）：「修改节点左右移动的逻辑，当节点左右放大时，
 * circuit-element-plug 不能跟着移动」—— 模块框（`circuit-component` /
 * `circuit-component-incomplete` / `fuse_box`）拉宽时，画在框边的 mini 插头
 * （连接桩，符号即元件插头）要钉在原地，不能被框边带着走、把连好的导线一起拽走。
 *
 * <p>为什么会跟着走：端口布局按**当前尺寸**重算 —— X6 的 NodeView 把 `size` 变更映射成
 * `['resize','ports','tools']` 三个 action（view/node 的 actions 表），其中 `ports` →
 * `renderPorts()` → `updatePortGroup()` 用 `Rectangle.fromSize(getSize())` 重跑
 * {@link modulePlugPortAnchor}：同侧默认位重新均分、左右边插头贴着框边（±PLUG_OUTSET）
 * → 插头整体跟着框动，连在上面的导线被一起拖动。
 *
 * <p>钉桩口径：**只有被拖的那条边上的插头跟着边缘走**（拖哪边哪边动，天经地义；
 * 若也钉死，插头会脱框漂进框内、导线穿框而过，反而坏图）；其余插头一律钉在缩放前的
 * **绝对坐标**上。模块框只放左右两个手柄、高度锁定，所以真正需要写的只有上/下边插头的
 * 沿线坐标 `args.x`：左/右边插头的沿线坐标是 y（高度不变 → 自动保持），横向坐标由 X6
 * `resize` 的 direction 锚定（拖右 = 左边缘固定、拖左 = 右边缘固定，见 model/node 的
 * quadrant 口径）→ 未被拖的一侧本就固定在绝对坐标上，无需干预。
 *
 * <p>写入走端口 `args`（与「插头沿边拖动摆位」同一机制：布局侧
 * {@link modulePlugPortAnchor} 优先读 args，重开图仍停在原处），且必须写在
 * `node:resizing` 里 —— Transform 的整段缩放在一个 `resize` batch 内
 * （startResizing 开批、mouseup 才 stopBatch），撤销时尺寸与插头位置一起回滚；
 * 同时逐帧钉桩才不会出现「拖动时插头跟着框跑、松手才弹回」的跳动。
 */
import type { Graph, Node } from '@antv/x6'
import { isModulePlugShape, MODULE_PLUG_EDGE_PADDING } from '../nodes/modulePlugPorts'

/** 模块框插头的四个边分组 */
const PLUG_GROUPS = ['top', 'bottom', 'left', 'right'] as const
type PlugGroup = (typeof PLUG_GROUPS)[number]

interface PlugPinEntry {
  portId: string
  group: PlugGroup
  /** 缩放前该插头锚点的绝对坐标（图坐标；锚点 = 插头头部，见 modulePlugPorts） */
  abs: { x: number; y: number }
}

/** 一个节点在一次缩放里的钉桩上下文（多选缩放时每个模块框各一份） */
interface ModulePlugResizePin {
  nodeId: string
  entries: PlugPinEntry[]
}

export function useModulePlugResize(getGraph: () => Graph | null) {
  /** 当前缩放会话的钉桩上下文；按的不是模块框缩放手柄时为 null */
  let pins: ModulePlugResizePin[] | null = null

  /**
   * 捕获阶段的 mousedown：若按在模块框的缩放手柄上，截屏各插头锚点的绝对坐标。
   *
   * 必须赶在 Transform 的 `startResizing`（目标阶段，手柄 DOM 自己的监听）之前 ——
   * 那一刻节点还没变形，拿到的才是缩放前的锚点。非缩放手柄 / 选中的不是模块框
   * → 清空上下文（下一次缩放重新截取，不残留）。
   */
  function captureOnHandleDown(e: MouseEvent) {
    pins = null
    const graph = getGraph()
    if (!graph || e.button !== 0) return
    // 手柄是 `.x6-widget-transform` 浮层容器内带 `data-position` 的 div；
    // 限定容器，避免误认 SVG 里别处的 data-position（如导线端点手柄）
    const handle = (e.target as HTMLElement | null)?.closest?.(
      '.x6-widget-transform [data-position]',
    ) as HTMLElement | null
    if (!handle) return
    // 模块框只暴露左右两个手柄（其余被 CSS 藏掉）；角手柄万一出现不钉桩，保持旧行为
    const dir = handle.dataset.position
    if (dir !== 'left' && dir !== 'right') return
    // 手柄浮层不属于任何节点 DOM，只能从选中集反查（与 useNodeResize 的
    // onResizeHandleMouseDown 同口径）；多选缩放时逐节点截屏，各钉各的
    const nodes = graph.getSelectedCells().filter((cell) => cell.isNode()) as Node[]
    const next: ModulePlugResizePin[] = []
    for (const node of nodes) {
      if (!isModulePlugShape(node.shape)) continue
      // 端口布局在渲染侧用的是 `Rectangle.fromSize(getSize())`（view/node#updatePortGroup），
      // 不是 getBBox（含描边，Vue 形状还可能被框外图元撑大）→ 这里同口径取绝对锚点
      const origin = node.getPosition()
      const entries: PlugPinEntry[] = []
      for (const group of PLUG_GROUPS) {
        for (const [portId, item] of Object.entries(node.getPortsPosition(group))) {
          const pos = item.position
          if (!Number.isFinite(pos.x) || !Number.isFinite(pos.y)) continue
          entries.push({
            portId,
            group,
            abs: { x: origin.x + pos.x, y: origin.y + pos.y },
          })
        }
      }
      if (entries.length > 0) next.push({ nodeId: node.id, entries })
    }
    pins = next.length > 0 ? next : null
  }

  /**
   * `node:resizing` 逐帧：把非拖拽边的插头钉回缩放前的绝对坐标。
   *
   * <p>与 applyHybridResize 同帧调用（模块框不是混合形状，两者互斥）；读的是模型
   * 尺寸 / 位置与端口 args，与渲染顺序无关。写 args 会触发一次端口重排，与 `size`
   * 变更自带的 `ports` action 合进同一帧的 confirmUpdate，不额外增加成本。
   */
  function pinOnResizing(node: Node) {
    if (!pins) return
    const pin = pins.find((item) => item.nodeId === node.id)
    if (!pin) return
    const origin = node.getPosition()
    const width = node.getSize().width
    for (const entry of pin.entries) {
      // 只钉上/下边：左/右边插头的沿线坐标是 y（模块框高度锁定、拉宽时不变），
      // 横向贴着框边由 X6 的锚定边决定 —— 拖哪边哪边跟着走，不归这里管
      if (entry.group !== 'top' && entry.group !== 'bottom') continue
      if (!node.hasPort(entry.portId)) continue
      const raw = entry.abs.x - origin.x
      // 与布局侧同口径的限位：框缩小到放不下时钳在留白处（插头不允许滑出框角）
      const value = Math.round(
        Math.min(
          Math.max(raw, MODULE_PLUG_EDGE_PADDING),
          Math.max(MODULE_PLUG_EDGE_PADDING, width - MODULE_PLUG_EDGE_PADDING),
        ),
      )
      const args: Record<string, any> = {
        ...node.getPortProp<Record<string, any>>(entry.portId, 'args'),
      }
      // 位置没变就不写：避免一次拖动散成一串无变化的模型变更
      if (args.x === value) continue
      args.x = value
      node.setPortProp(entry.portId, 'args', args)
    }
  }

  /** 清空钉桩上下文（一次缩放结束 / 组件卸载） */
  function clearPin() {
    pins = null
  }

  return { captureOnHandleDown, pinOnResizing, clearPin }
}
