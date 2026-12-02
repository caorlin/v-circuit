<template>
  <div ref="rootEl" class="relay-node">
    <!-- 默认几何为官方符号库 sym-relay 的逐条移植（见 relaySymbol.ts）：
         灰底黑框 + 内框 + 85/86 线圈 + 30/87/87a 触点 + 机械联动虚线 + 器件名。
         节点 data.symbol 携带合法重绘几何时优先渲染重绘版。 -->
    <svg class="relay-svg" :viewBox="symbol.viewBox" preserveAspectRatio="none">
      <component v-for="(el, i) in symbol.elements" :is="el.tag" :key="i" v-bind="el.attrs">{{ el.text }}</component>
    </svg>
    <!-- 编号/名称（标准 1.11：位于继电器框右上角、居左对齐）：
         由节点数据驱动，**只在确有真实名称时才画**（v-if 保证无名称时不产生空 <span>）。
         文字按与导出**同一函数/同一像素上限**预截断（relayInstanceText），超长时两侧一致且不压引脚号。
         符号本体自带的通用名「继电器」已画在几何里（框内右侧），右上角不再重复兜底。 -->
    <span v-if="relayName" class="relay-name" :title="relayName" :style="nameStyle">{{ relayName }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import type { Node } from '@antv/x6'
import { RELAY_GEOMETRY, relayInstanceText } from '@/components/nodes/relaySymbol'
import { resolveGeometry } from '@/components/nodes/symbolElement'
import { themeVarsForShape } from '@/components/nodes/symbolRegistry'
import { useNodeTheme } from '@/stores/nodeTheme'

const { symbolOf, tokensOf } = useNodeTheme()

const props = defineProps<{
  node?: Node
  id?: string
  name?: string
  label?: string
}>()

const nodeData = computed(() => (props.node?.getData?.() || {}) as Record<string, any>)

/**
 * 节点当前像素宽（= 画布 foreignObject 宽 = 导出侧 `w`）—— 供实例名按同一像素上限截断。
 * 初次渲染用 X6 节点尺寸（同步可得），之后由 ResizeObserver 跟踪缩放/改尺寸，
 * 保证「画布可见文字」与「导出可见文字」在任意节点宽下都一致。
 */
const rootEl = ref<HTMLElement | null>(null)
const nodeWidth = ref<number>(props.node?.getSize?.()?.width ?? 0)
let resizeObserver: ResizeObserver | null = null
onMounted(() => {
  const el = rootEl.value
  if (!el) return
  if (el.clientWidth > 0) nodeWidth.value = el.clientWidth
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      nodeWidth.value = el.clientWidth
    })
    resizeObserver.observe(el)
  }
})
onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
})

/** 右上角实例编号/名称：无名称→空串（不画）；超长→按 `relayInstanceText` 截断（与导出同源） */
const relayName = computed(() => relayInstanceText(nodeData.value, nodeWidth.value))
/** 名称文字色取继电器主题 tokens（样式面板「文字颜色」即时生效） */
const nameStyle = computed(() => {
  const tokens = tokensOf('circuit-relay')
  return {
    color: tokens.fontColor,
    fontFamily: tokens.fontFamily,
    fontSize: '8px',
  }
})

/** 几何：data.symbol → 项目级重绘 → 内置 sym-relay；底色/线条/外框线宽/文字色走项目主题 */
const symbol = computed(() =>
  resolveGeometry(
    nodeData.value.symbol ?? symbolOf('circuit-relay'),
    RELAY_GEOMETRY,
    themeVarsForShape('circuit-relay'),
  ),
)
</script>

<style scoped>
.relay-node {
  position: relative;
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: move;
  user-select: none;
  overflow: hidden;
}

.relay-svg {
  width: 100%;
  height: 100%;
  display: block;
}

/* 编号/名称：继电器框右上角起排、向左延伸，文字居左对齐（内边距 4px）。
   超长截断由 `relayInstanceText`（与导出同一函数/同一像素上限）完成，CSS 只负责不换行 ——
   不在这里用 `ellipsis`，否则「CSS 按实际宽度截」与「导出按估算宽度截」会得到不同文字。 */
.relay-name {
  position: absolute;
  top: 2px;
  right: 4px;
  text-align: left;
  line-height: 1.2;
  white-space: nowrap;
  pointer-events: none;
}
</style>
