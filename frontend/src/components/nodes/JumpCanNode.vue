<template>
  <div class="jump-node">
    <!-- 至CAN系统原理图转接符（几何见 jumpCanSymbol.ts，逐条照抄《电器符号.ai》符号库）：
         一条带中央尖峰的长波浪线。
         节点 data.symbol 携带合法重绘几何时优先渲染重绘版；文字仍由组件负责。 -->
    <svg
      class="jump-shape"
      :viewBox="symbol.viewBox"
      xmlns="http://www.w3.org/2000/svg"
      width="100%"
      height="100%"
      preserveAspectRatio="xMidYMid meet"
    >
      <component v-for="(el, i) in symbol.elements" :is="el.tag" :key="i" v-bind="el.attrs">{{ el.text }}</component>
    </svg>
    <!-- 说明文字：符号库里「至CAN系统原理图」标在符号右侧（是可编辑说明、非符号本体）。
         节点名称有值时画名称、无名称时回退默认文案，保证符号始终可辨识（与搭铁回退 'GND'、
         继电器回退 '继电器' 同一惯例）；默认文案**不写进 data**，只在此兜底。 -->
    <span class="jump-label" :title="label" :style="labelStyle">{{ label }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Node } from '@antv/x6'
import { JUMP_CAN_GEOMETRY, jumpCanLabel } from './jumpCanSymbol'
import { resolveGeometry } from './symbolElement'
import { useNodeTheme } from '@/stores/nodeTheme'
import { outsideLabelText } from '@/utils/text-fit'

const props = defineProps<{
  node?: Node
  id?: string
  name?: string
  label?: string
  /** 调色板预览用：只画符号图形，不画右侧说明文字（调色板条目已有文案，避免溢出图标框） */
  hideLabel?: boolean
}>()
const nodeData = computed(() => (props.node?.getData?.() || {}) as Record<string, any>)

/** 样式 tokens：线色与文字色/字号 */
const { tokensOf, symbolOf } = useNodeTheme()
const tokens = computed(() => tokensOf('circuit-jump-can'))
/** 说明文字字号：画布与导出同取此值，截断预算按它换算 */
const fontSize = computed(() => tokens.value.fontSize ?? 10)
const labelStyle = computed(() => ({
  color: tokens.value.fontColor,
  fontSize: `${fontSize.value}px`,
  fontFamily: tokens.value.fontFamily,
}))

/**
 * 说明文字：判据 `jumpCanLabel`（名称有效→名称，否则回退默认文案），
 * 再经 `outsideLabelText` 按「外侧文本统一预算」截断 —— 与导出同一函数/同一预算，两侧逐字一致。
 */
const label = computed(() =>
  props.hideLabel ? '' : outsideLabelText(jumpCanLabel(nodeData.value), fontSize.value),
)

/** 几何：data.symbol → 项目级重绘 → 内置；线色经 {{stroke}} 绑定 */
const symbol = computed(() =>
  resolveGeometry(nodeData.value.symbol ?? symbolOf('circuit-jump-can'), JUMP_CAN_GEOMETRY, {
    stroke: tokens.value.stroke ?? '#111827',
  }),
)
</script>

<style scoped>
.jump-node {
  position: relative;
  width: 100%;
  height: 100%;
  cursor: move;
  user-select: none;
}

.jump-shape {
  transition: filter 0.18s ease;
}

.jump-node:hover .jump-shape {
  filter: brightness(0.92);
}

/* 说明文字：位于转接符右侧、左对齐、垂直居中 */
.jump-label {
  position: absolute;
  left: 100%;
  top: 50%;
  transform: translateY(-50%);
  margin-left: 4px;
  white-space: nowrap;
  text-align: left;
}
</style>
