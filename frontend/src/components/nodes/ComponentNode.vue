<template>
  <div class="comp-node" :class="compClass">
    <!-- 主模块 / 次模块 / 电源框：普通模块为浅蓝矩形 + 黑色细边，电源框为灰色 -->
    <svg
      class="comp-shape"
      :viewBox="symbol.viewBox"
      width="100%"
      height="100%"
      preserveAspectRatio="none"
    >
      <component v-for="(el, i) in symbol.elements" :is="el.tag" :key="i" v-bind="el.attrs">{{ el.text }}</component>
    </svg>
    <div class="comp-name" :title="displayLabel" :style="nameStyle">{{ displayLabel }}</div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Node } from '@antv/x6'
import { COMPONENT_GEOMETRY } from './componentSymbol'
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
/**
 * 显示名称：用 `??` 而不是 `||` —— 显式把名称改成空字符串时，画布上也应为空；
 * 只有完全没有名称字段（后端未下发、历史数据缺失）时才回退到节点 id。
 */
const displayLabel = computed(() => {
  const raw = props.label ?? props.name ?? nodeData.value.label ?? nodeData.value.name
  return raw != null ? String(raw) : props.id || nodeData.value.id || ''
})
/** 依据 type 判断是否为电源框（灰色）：power / 电源 */
const compClass = computed(() => {
  const type = String(props.type || nodeData.value.type || 'component').toLowerCase()
  return type.includes('power') || type.includes('电源') ? 'comp-power' : 'comp-component'
})

/** 样式 tokens：电源框与普通模块是同一组件的两个主题变体（改色即时生效） */
const { tokensOf, symbolOf } = useNodeTheme()
const tokens = computed(() => {
  const key = compClass.value === 'comp-power' ? 'circuit-power-box' : 'circuit-component'
  return tokensOf(key)
})
const nameStyle = computed(() => ({
  color: tokens.value.fontColor,
  fontSize: `${tokens.value.fontSize ?? 11}px`,
  fontWeight: tokens.value.fontWeight,
  fontFamily: tokens.value.fontFamily,
}))

/** 几何：data.symbol → 对应变体的项目级重绘 → 内置模块框；主题 tokens 经 {{fill}}/{{stroke}}/{{sw}}/{{rx}} 绑定 */
const symbol = computed(() =>
  resolveGeometry(
    nodeData.value.symbol ??
      symbolOf(compClass.value === 'comp-power' ? 'circuit-power-box' : 'circuit-component'),
    COMPONENT_GEOMETRY,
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
.comp-node {
  position: relative;
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  cursor: move;
  user-select: none;
  overflow: hidden;
}

.comp-shape {
  position: absolute;
  inset: 0;
  /* 悬停反馈走整图亮度：不写死颜色，任何填充色（默认/自定义/AI 回填/多色几何）都不跳色 */
  transition: filter 0.18s ease;
}

.comp-node:hover .comp-shape {
  filter: brightness(0.92);
}

.comp-name {
  position: relative;
  max-width: 90%;
  text-align: center;
  line-height: 1.2;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
