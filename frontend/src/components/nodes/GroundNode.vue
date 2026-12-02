<template>
  <div class="ground-node">
    <!-- 搭铁点符号（几何见 groundSymbol.ts，与原《电器符号.ai》实测重绘逐条对齐）：
         三条递减横线、最长在上，无竖线、无圆头。
         节点 data.symbol 携带合法重绘几何时优先渲染重绘版；编号文字仍由组件负责。
         preserveAspectRatio="none"：符号要铺满「4.869×1.517mm」的节点框 —— 几何 viewBox
         比例（2.14）与框比例（3.21）不同，用 meet 会在框内留白、导出的实际尺寸也就对不上表。 -->
    <svg class="ground-svg" :viewBox="symbol.viewBox" preserveAspectRatio="none">
      <component v-for="(el, i) in symbol.elements" :is="el.tag" :key="i" v-bind="el.attrs">{{ el.text }}</component>
    </svg>
    <span class="ground-label" :style="labelStyle">{{ label }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Node } from '@antv/x6'
import { GROUND_GEOMETRY, groundDisplayName } from './groundSymbol'
import { resolveGeometry } from './symbolElement'
import { useNodeTheme } from '@/stores/nodeTheme'

// 注意：x6-vue-shape 只向节点组件注入 `node` / `graph`，**不注入 `data`**。
// 因此编号必须以 props.node.getData() 为真源；`props.data` 仅作历史兼容（几乎总是 undefined），
// 最后才回落 'GND'（空数据兜底）。旧实现只读 props.data?.name，永远走 'GND'，把 G12 写死成 GND。
const props = defineProps<{ node?: Node; data?: { name?: string; symbol?: unknown } }>()

/** 样式 tokens：符号线色与编号文字色/字号（默认即规范黑），经 {{stroke}} 绑定进几何 */
const { tokensOf, symbolOf } = useNodeTheme()
const tokens = computed(() => tokensOf('circuit-ground'))
const labelStyle = computed(() => ({
  color: tokens.value.fontColor,
  fontSize: `${tokens.value.fontSize ?? 9}px`,
  fontWeight: tokens.value.fontWeight,
  fontFamily: tokens.value.fontFamily,
}))

const nodeData = computed(() => (props.node?.getData?.() || {}) as Record<string, any>)
/**
 * 搭铁点编号（标准 1.1.3：按线束图纸 / 整车原理图命名，如 G12）。
 * 判据与导出侧**同源**（`groundDisplayName`）：名称有效→名称，否则回落 'GND'——
 * 不再各自写一份回落逻辑，避免「画布 GND、导出一截 circuit-…」的口径分裂。
 *
 * `props.data?.name` 仅作历史兼容（x6-vue-shape 只注入 node/graph，几乎总是 undefined）：
 * 节点数据无 name 时才用它，保持原行为。
 */
const label = computed(() =>
  groundDisplayName({
    ...nodeData.value,
    name: nodeData.value.name ?? props.data?.name,
  }),
)
const symbol = computed(() =>
  resolveGeometry(nodeData.value.symbol ?? symbolOf('circuit-ground'), GROUND_GEOMETRY, {
    stroke: tokens.value.stroke ?? '#111827',
  }),
)
</script>

<style scoped>
/*
 * 节点框 = 物理尺寸（4.869×1.517mm × 4 单位/mm = 19.476×6.068），符号必须铺满框内，
 * 不能再用固定 px —— 否则改成标准尺寸后 60×28 的图形会溢出到框外。
 */
.ground-node {
  position: relative;
  width: 100%;
  height: 100%;
  cursor: move;
  user-select: none;
}

.ground-svg {
  width: 100%;
  height: 100%;
  display: block;
  /* 几何 viewBox 紧贴三条线（含首末线中线），线宽会探出框外半个 stroke；
     不允许裁切，否则最上/最下那条横线会被切掉一半 */
  overflow: visible;
}

/* 编号放在框外下方（与导出侧 y = h*0.7 + fontSize + 1 同口径），6 单位高的框里塞不下 9px 文字 */
.ground-label {
  position: absolute;
  left: 50%;
  top: 100%;
  margin-top: 1px;
  transform: translateX(-50%);
  white-space: nowrap;
  pointer-events: none;
}
</style>
