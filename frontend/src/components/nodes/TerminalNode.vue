<template>
  <div class="terminal-node">
    <!-- 对接插件（几何见 terminalSymbol.ts，逐条照抄《电器符号.ai》导出的 对插件.svg）：
         白色外壳内自上而下为 顶部引线 → 扁拱形 → 加粗黑芯 → 底部引线。
         节点 data.symbol 携带合法重绘几何时优先渲染重绘版；插件标识仍由组件负责。 -->
    <svg
      class="terminal-shape"
      :viewBox="symbol.viewBox"
      xmlns="http://www.w3.org/2000/svg"
      width="100%"
      height="100%"
      preserveAspectRatio="xMidYMid meet"
    >
      <component v-for="(el, i) in symbol.elements" :is="el.tag" :key="i" v-bind="el.attrs">{{ el.text }}</component>
    </svg>
    <!-- 插件对编号：显示在插件**右侧**、左对齐；插件对名称（如 CN08《IP69）拆成两行显示。
         侧别依据《电器符号》符号表（FB30/FB63 在符号右侧两行、针脚号 23 在左侧），
         与标准 1.4「对接插件编号位于接插件右侧并右对齐，针脚号位于接插件的左侧」一致。 -->
    <span
      v-if="terminalLines.length"
      class="terminal-code vc-mono"
      :title="terminalTitle"
      :style="codeStyle"
    >
      <span v-for="(line, i) in terminalLines" :key="i" class="terminal-code__line">{{ line }}</span>
    </span>
    <!-- 针脚号：显示在插件**左侧**、右对齐（与插件对编号分居符号两侧） -->
    <span v-if="pinNo" class="terminal-pin vc-mono" :style="codeStyle">{{ pinNo }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Node } from '@antv/x6'
import { TERMINAL_GEOMETRY } from './terminalSymbol'
import { resolveGeometry } from './symbolElement'
import { pluginDisplayLines, pluginDisplayText } from '@/utils/plugin-code'
import { outsideLabelText } from '@/utils/text-fit'
import { useNodeTheme } from '@/stores/nodeTheme'

const props = defineProps<{ node?: Node; id?: string; name?: string; label?: string }>()
const nd = computed(() => (props.node?.getData() || {}) as Record<string, any>)

const nodeId = computed(() => props.id || nd.value.id || '')

/**
 * 标识来源：**节点名称优先**（属性面板「名称」= 后端 `nodes[].label`，如 `CN08 IP69`），
 * 按空白/分隔符拆行显示，不再从节点 id 里解析（见 `@/utils/plugin-code`）。
 */
const displaySource = computed(() => ({
  id: nodeId.value,
  label: nd.value.label,
  name: nd.value.name,
}))

/**
 * 针脚号：画在插件本体**左侧**（标准 1.4 /《电器符号》符号表：针脚号在接插件左侧、
 * 插件对编号在右侧）。取值以 `data.pinNumber` 为准 —— `addX6Node` 在载入时会把
 * 后端 `ports[].pinNo` 回填到该字段，画布与导出共用同一来源。
 */
const pinNo = computed(() => {
  const raw = nd.value.pinNumber
  const pin = raw == null ? '' : String(raw).trim()
  return pin ? outsideLabelText(pin, fontSize.value) : ''
})

/** 样式 tokens：线稿色（引线+黑芯）与插件标识文字（改色即时生效） */
const { tokensOf, symbolOf } = useNodeTheme()
const tokens = computed(() => tokensOf('circuit-terminal'))
/** 标识字号：画布与导出同取此值，截断预算按它换算 */
const fontSize = computed(() => tokens.value.fontSize ?? 10)
const codeStyle = computed(() => ({
  color: tokens.value.fontColor,
  fontSize: `${fontSize.value}px`,
  fontFamily: tokens.value.fontFamily,
}))

/**
 * 插件标识各行：判据 `pluginDisplayLines`（拆行），每行再经 `outsideLabelText` 按
 * 「外侧文本统一预算」截断 —— 与导出同一函数/同一预算，两侧逐字一致
 * （原先对接插件两侧都不截断、无上限，本轮纳入统一口径）。
 */
const terminalLines = computed(() =>
  pluginDisplayLines(displaySource.value).map((line) => outsideLabelText(line, fontSize.value)),
)

/** 悬停提示用单行全称，如 `CN08 / IP69` */
const terminalTitle = computed(() => pluginDisplayText(displaySource.value) || undefined)

/** 几何：data.symbol → 项目级重绘 → 内置；线色经 {{stroke}} 绑定 */
const symbol = computed(() =>
  resolveGeometry(nd.value.symbol ?? symbolOf('circuit-terminal'), TERMINAL_GEOMETRY, {
    stroke: tokens.value.stroke ?? '#111827',
  }),
)
</script>

<style scoped>
.terminal-node {
  position: relative;
  width: 100%;
  height: 100%;
  cursor: move;
  user-select: none;
}

/* 静态绘制（fill/stroke/线宽）已全部进几何 attrs；
   悬停反馈走整图亮度：不写死颜色，任何线色（默认/自定义/AI 回填）都不跳色 */
.terminal-shape {
  transition: filter 0.18s ease;
}

.terminal-node:hover .terminal-shape {
  filter: brightness(0.92);
}

/* 插件对编号：位于插件本体**右侧**、左对齐；插件对名称分两行（色/字号来自主题 tokens） */
.terminal-code {
  position: absolute;
  left: 100%;
  top: 50%;
  transform: translateY(-50%);
  margin-left: 4px;
  line-height: 1.25;
  text-align: left;
}

.terminal-code__line {
  display: block;
  white-space: nowrap;
}

/* 针脚号：位于插件本体**左侧**、右对齐（与右侧的插件对编号分居符号两侧） */
.terminal-pin {
  position: absolute;
  right: 100%;
  top: 50%;
  transform: translateY(-50%);
  margin-right: 4px;
  line-height: 1.25;
  text-align: right;
  white-space: nowrap;
}
</style>
