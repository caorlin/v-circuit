<template>
  <div class="incomplete-node">
    <!-- 部分展示主模块：浅蓝底 + 黑色细边，右边框为“断裂/待续”的 S 型波形曲线
         （几何见 componentSymbol.ts；data.symbol 合法重绘几何时优先渲染） -->
    <svg
      class="node-shape"
      :viewBox="symbol.viewBox"
      width="100%"
      height="100%"
      preserveAspectRatio="none"
    >
      <component v-for="(el, i) in symbol.elements" :is="el.tag" :key="i" v-bind="el.attrs">{{ el.text }}</component>
    </svg>
    <div class="node-content">
      <div class="node-name" :title="displayLabel" :style="nameStyle">{{ displayLabel }}</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import type { Node } from '@antv/x6'
import { INCOMPLETE_STANDARD_SIZE, incompleteGeometry } from './componentSymbol'
import { resolveGeometry } from './symbolElement'
import { useNodeTheme } from '@/stores/nodeTheme'

const props = defineProps<{
  node?: Node
  id?: string
  name?: string
  label?: string
  type?: string
}>()

const nodeData = computed(() => (props.node?.getData() || {}) as Record<string, any>)
/** 同 ComponentNode：名称显式为空的应显示为空，只有名称字段缺失时才回退到 id */
const displayLabel = computed(() => {
  const raw = props.label ?? props.name ?? nodeData.value.label ?? nodeData.value.name
  return raw != null ? String(raw) : props.id || nodeData.value.id || ''
})

/** 样式 tokens：与主模块同一套规范色，主题化后可按标准单独覆盖 */
const { tokensOf, symbolOf } = useNodeTheme()
const tokens = computed(() => tokensOf('circuit-component-incomplete'))
const nameStyle = computed(() => ({
  color: tokens.value.fontColor,
  fontSize: `${tokens.value.fontSize ?? 11}px`,
  fontWeight: tokens.value.fontWeight,
  fontFamily: tokens.value.fontFamily,
}))

/**
 * 节点尺寸不是 Vue 的响应式数据，而撕裂边要按实际尺寸现生成，所以订阅 X6 的
 * `change:size` 把版本号推一格让几何重算。不能改成「尺寸变化就重挂组件」——
 * Transform 拖拽时每帧都写 size，重挂既贵又在手柄下闪。
 */
const sizeTick = ref(0)
function bumpSize() {
  sizeTick.value += 1
}
onMounted(() => {
  props.node?.on('change:size', bumpSize)
})
onBeforeUnmount(() => {
  props.node?.off('change:size', bumpSize)
})

const nodeSize = computed(() => {
  // 依赖版本号触发重算，取值本身仍来自 X6
  void sizeTick.value
  const size = props.node?.getSize()
  return size && Number.isFinite(size.width) && Number.isFinite(size.height)
    ? size
    : INCOMPLETE_STANDARD_SIZE
})

/** 几何：data.symbol → 项目级重绘 → 内置撕裂模块框（内置按当前尺寸生成，弧度不随缩放变形） */
const symbol = computed(() =>
  resolveGeometry(
    nodeData.value.symbol ?? symbolOf('circuit-component-incomplete'),
    incompleteGeometry(nodeSize.value.width, nodeSize.value.height),
    {
      fill: tokens.value.fill ?? '#c5e5f6',
      stroke: tokens.value.stroke ?? '#040000',
      sw: String(tokens.value.strokeWidth ?? 1),
      rx: String(tokens.value.rx ?? 0),
    },
  ),
)
</script>

<style scoped>
.incomplete-node {
  position: relative;
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  cursor: move;
  user-select: none;
}

.node-shape {
  position: absolute;
  inset: 0;
  /* 悬停反馈走整图亮度：不写死颜色，任何填充色（默认/自定义/AI 回填/多色几何）都不跳色 */
  transition: filter 0.18s ease;
}

.incomplete-node:hover .node-shape {
  filter: brightness(0.92);
}

.node-content {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  max-width: 78%;
}

.node-name {
  text-align: center;
  line-height: 1.2;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
