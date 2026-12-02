<template>
  <div class="fusebox-node" :style="themeVars">
    <span v-if="displayLabel" class="fusebox-label" :title="displayLabel">{{ displayLabel }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Node } from '@antv/x6'
import { useNodeTheme } from '@/stores/nodeTheme'

const props = defineProps<{ node?: Node; id?: string; name?: string; label?: string }>()
const nd = computed(() => (props.node?.getData?.() || {}) as Record<string, any>)
/** 名称为空字符串时显示为空；仅当完全没有名称字段时才给默认文案 */
const displayLabel = computed(
  () => props.label ?? props.name ?? nd.value.label ?? nd.value.name ?? '保险丝盒',
)

/** 样式 tokens 以 CSS 变量注入；悬停反馈用整图 brightness，不覆盖主题色 */
const { tokensOf } = useNodeTheme()
const tokens = computed(() => tokensOf('fuse_box'))
const themeVars = computed(() => ({
  '--fb-fill': tokens.value.fill,
  '--fb-stroke': tokens.value.stroke,
  '--fb-stroke-width': `${tokens.value.strokeWidth ?? 1}px`,
  '--fb-radius': `${tokens.value.rx ?? 0}px`,
  '--fb-font-color': tokens.value.fontColor,
  '--fb-font-size': `${tokens.value.fontSize ?? 12}px`,
  '--fb-font-weight': String(tokens.value.fontWeight ?? 700),
  '--fb-font-family': tokens.value.fontFamily,
}))
</script>

<style scoped>
.fusebox-node {
  position: relative;
  width: 100%;
  height: 100%;
  /* 规范（电源框/灰色框架）：灰色 #DBDDDD 填充 + 黑色细描边，直角边框
     （色值来自主题 tokens 的 CSS 变量，var 兜底即默认规范色） */
  background: var(--fb-fill, #dbdddd);
  border: var(--fb-stroke-width, 1px) solid var(--fb-stroke, #000000);
  border-radius: var(--fb-radius, 0);
  cursor: move;
  user-select: none;
  /* 悬停反馈走整图亮度：不写死颜色，任何填充色（默认/自定义/AI 回填）都不跳色 */
  transition: filter 0.18s ease;
}

.fusebox-node:hover {
  filter: brightness(0.94);
}

/* 名称：标准 1.11「保险盒名称位于保险盒右上角」——右上角起排、向左延伸，文字居左对齐，内边距 4px */
.fusebox-label {
  position: absolute;
  top: 4px;
  right: 4px;
  max-width: 92%;
  font-size: var(--fb-font-size, 12px);
  font-weight: var(--fb-font-weight, 700);
  font-family: var(--fb-font-family, inherit);
  color: var(--fb-font-color, #374151);
  text-align: left;
  line-height: 1.2;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
