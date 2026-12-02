<template>
  <div class="harness-node">
    <!-- 电源节点（30 常电 + IG 点火回路）：每根一线并排画出，左右两端各标一次线号
         （标准 1.2.5 示例图：30A/IG1… 在母线左右两端各标一次；线色/文字样式来自主题 tokens） -->
    <div v-for="(no, i) in labels" :key="i" class="harness-node__row">
      <span class="harness-node__no vc-mono" :style="noStyle">{{ no }}</span>
      <span class="harness-node__line" :style="{ borderTopColor: tokens.stroke }" />
      <span class="harness-node__no harness-node__no--right vc-mono" :style="noStyle">{{ no }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Node } from '@antv/x6'
import { useNodeTheme } from '@/stores/nodeTheme'

const props = defineProps<{ node?: Node; id?: string; name?: string; label?: string }>()
const nd = computed(() => (props.node?.getData() || {}) as Record<string, any>)

/** 线号列表（来自节点 data.labels）；为空时给一行占位，避免空节点 */
const labels = computed<string[]>(() => {
  const arr = nd.value.labels
  if (Array.isArray(arr) && arr.length) return arr.map((x: any) => String(x ?? ''))
  return ['']
})

const { tokensOf } = useNodeTheme()
const tokens = computed(() => tokensOf('circuit-power'))
const noStyle = computed(() => ({
  color: tokens.value.fontColor,
  fontSize: `${tokens.value.fontSize ?? 10}px`,
  fontFamily: tokens.value.fontFamily,
}))
</script>

<style scoped>
.harness-node {
  display: flex;
  flex-direction: column;
  width: 100%;
  height: 100%;
  cursor: move;
  user-select: none;
}

/* 行高等分：第 i 行中心恰在 (i+0.5)/n，与 harnessPorts 的百分比桩位对齐 */
.harness-node__row {
  flex: 1 1 0;
  min-height: 0;
  display: flex;
  align-items: center;
}

.harness-node__no {
  flex: 0 0 auto;
  min-width: 34px;
  padding-right: 4px;
  line-height: 1;
  text-align: right;
  white-space: nowrap;
}

/* 右端线号：与左端同样式，但改为居左对齐、向左留内边距（线号落在横线右端之外） */
.harness-node__no--right {
  padding-right: 0;
  padding-left: 4px;
  text-align: left;
}

.harness-node__line {
  flex: 1 1 auto;
  height: 0;
  border-top: 1.2px solid #111827;
}
</style>
