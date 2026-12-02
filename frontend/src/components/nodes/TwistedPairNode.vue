<template>
  <div class="twisted-node">
    <!-- 双绞线符号（几何见 twistedSymbol.ts，与原《电器符号.ai》实测重绘逐条对齐）：
         两端半圆 + 两条交叉斜线。节点 data.symbol 携带合法重绘几何时优先渲染重绘版。 -->
    <svg :viewBox="symbol.viewBox" preserveAspectRatio="xMidYMid meet">
      <component v-for="(el, i) in symbol.elements" :is="el.tag" :key="i" v-bind="el.attrs">{{ el.text }}</component>
    </svg>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Node } from '@antv/x6'
import { TWISTED_GEOMETRY } from './twistedSymbol'
import { resolveGeometry } from './symbolElement'
import { useNodeTheme } from '@/stores/nodeTheme'

// 双绞线标记：∞ 形扭结符号，叠放在导线上表示双绞；线色来自主题 tokens
const props = defineProps<{ node?: Node }>()

const { tokensOf, symbolOf } = useNodeTheme()
const tokens = computed(() => tokensOf('circuit-twisted'))

const nodeData = computed(() => (props.node?.getData?.() || {}) as Record<string, any>)
const symbol = computed(() =>
  resolveGeometry(nodeData.value.symbol ?? symbolOf('circuit-twisted'), TWISTED_GEOMETRY, {
    stroke: tokens.value.stroke ?? '#123c5c',
  }),
)
</script>

<style scoped>
.twisted-node {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: move;
  user-select: none;
}

.twisted-node svg {
  width: 100%;
  height: 100%;
  display: block;
  /* 悬停反馈走整图亮度：不写死颜色，任何线色（默认/自定义/AI 回填）都不跳色 */
  transition: filter 0.18s ease;
}

.twisted-node:hover svg {
  filter: brightness(0.92);
}
</style>
