<template>
  <div class="element-plug-node">
    <!-- 元件插头（几何见 elementPlugSymbol.ts，逐条照抄《电器符号.ai》符号库）：
         白色圆头外壳内自上而下为 中央黑芯 → 半圆拱 → 底部竖引线。
         朝向由 data.orientation 驱动（down 默认 / left / up / right，见 elementPlugSymbol.ts）：
         viewBox 与内容组 transform 都取自共享的 elementPlugFrame（画布/导出同源）—— 横放时
         viewBox 换成 13.99×7.88，图形绕中心旋转后平移回原点，节点宽高由 viewer 同步互换。
         节点 data.symbol 携带合法重绘几何时优先渲染重绘版；编号标识仍由组件负责。 -->
    <svg
      class="plug-shape"
      :viewBox="frame.viewBox"
      xmlns="http://www.w3.org/2000/svg"
      width="100%"
      height="100%"
      preserveAspectRatio="xMidYMid meet"
    >
      <g :transform="frame.transform || undefined">
        <component v-for="(el, i) in symbol.elements" :is="el.tag" :key="i" v-bind="el.attrs">{{ el.text }}</component>
      </g>
    </svg>
    <!-- 编号标识：符号库示例编号 CN04-1 的 text 在符号**右缘起排、向右延伸**
         （x=865.45 ≈ 外壳右缘），故标识画在符号右侧、居左对齐（与对接插件的「左侧」相反）。
         ⚠️ 唯一例外：引线朝右（orientation='right'）时编号改挂**左侧**——
         引线在右会压住右侧文字，而左侧正对圆头外侧，既贴符号又不挡线。 -->
    <span
      v-if="label"
      class="plug-code vc-mono"
      :class="{ 'plug-code--left': labelOnLeft }"
      :title="label"
      :style="codeStyle"
    >{{ label }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Node } from '@antv/x6'
import {
  ELEMENT_PLUG_GEOMETRY,
  elementPlugCodeOf,
  elementPlugFrame,
  elementPlugOrientationOf,
} from './elementPlugSymbol'
import { resolveGeometry } from './symbolElement'
import { outsideLabelText } from '@/utils/text-fit'
import { useNodeTheme } from '@/stores/nodeTheme'

const props = defineProps<{
  node?: Node
  id?: string
  name?: string
  label?: string
  /** 调色板预览用：只画符号图形，不画右侧编号（调色板条目已有文案，避免溢出图标框） */
  hideLabel?: boolean
}>()
const nodeData = computed(() => (props.node?.getData?.() || {}) as Record<string, any>)

/** 朝向（引线指向；viewer 的「调整朝向」写 data.orientation，本组件只读渲染） */
const orientation = computed(() => elementPlugOrientationOf(nodeData.value))
/** 编号位置：引线朝右时挂左侧（见模板注释），其余朝向保持右侧 */
const labelOnLeft = computed(() => orientation.value === 'right')

/** 样式 tokens：线稿色与标识文字色/字号（改色即时生效） */
const { tokensOf, symbolOf } = useNodeTheme()
const tokens = computed(() => tokensOf('circuit-element-plug'))
/** 标识字号：画布与导出同取此值，截断预算按它换算 */
const fontSize = computed(() => tokens.value.fontSize ?? 10)
const codeStyle = computed(() => ({
  color: tokens.value.fontColor,
  fontSize: `${fontSize.value}px`,
  fontFamily: tokens.value.fontFamily,
}))

/**
 * 编号标识（源符号示例 `CN04-1`）：判据 `elementPlugCodeOf`（名称无效→不画），
 * 再经 `outsideLabelText` 按「外侧文本统一预算」截断 —— **与导出同一函数/同一预算**，
 * 保证同一名称画布与导出可见文字逐字一致。
 */
const label = computed(() =>
  props.hideLabel ? '' : outsideLabelText(elementPlugCodeOf(nodeData.value), fontSize.value),
)

/** 几何：data.symbol → 项目级重绘 → 内置；线色经 {{stroke}} 绑定 */
const symbol = computed(() =>
  resolveGeometry(nodeData.value.symbol ?? symbolOf('circuit-element-plug'), ELEMENT_PLUG_GEOMETRY, {
    stroke: tokens.value.stroke ?? '#111827',
  }),
)

/** 朝向渲染框：viewBox + 内容旋转（与导出共用同一函数；基准取本符号实际 viewBox） */
const frame = computed(() =>
  elementPlugFrame(orientation.value, symbol.value.viewBoxWidth, symbol.value.viewBoxHeight),
)
</script>

<style scoped>
.element-plug-node {
  position: relative;
  width: 100%;
  height: 100%;
  cursor: move;
  user-select: none;
}

/* 静态绘制（fill/stroke/线宽）已全部进几何 attrs；
   悬停反馈走整图亮度：不写死颜色，任何线色（默认/自定义/AI 回填）都不跳色 */
.plug-shape {
  transition: filter 0.18s ease;
}

.element-plug-node:hover .plug-shape {
  filter: brightness(0.92);
}

/* 编号标识：位于插头本体右侧、左对齐、垂直居中 */
.plug-code {
  position: absolute;
  left: 100%;
  top: 50%;
  transform: translateY(-50%);
  margin-left: 4px;
  white-space: nowrap;
  text-align: left;
}

/* 引线朝右（orientation='right'）时编号挂左侧（圆头外侧）：镜像右侧布局，
   避免压在引线/导线上。与 svg-export 的对应分支保持同一侧。 */
.plug-code--left {
  left: auto;
  right: 100%;
  margin-left: 0;
  margin-right: 4px;
  text-align: right;
}
</style>
