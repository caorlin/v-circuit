<template>
  <div class="fuse-node">
    <!-- 默认几何为《电器符号.ai》官方符号库 sym-fuse 的逐条移植（见 fuseSymbol.ts）：
         白底黑框外壳 + 「彩色 S 熔丝带 + 上下圆片」+ 0.5pt 黑色包边。
         熔丝色经 `color` 注入，图元内的 currentColor 由它解析（与符号库 <use color=…> 同机制）。
         节点 data.symbol 携带合法重绘几何时优先渲染重绘版。 -->
    <svg
      class="fuse-svg"
      :viewBox="symbol.viewBox"
      preserveAspectRatio="none"
      :style="{ color: spec.color }"
    >
      <component v-for="(el, i) in symbol.elements" :is="el.tag" :key="i" v-bind="el.attrs">{{ el.text }}</component>
    </svg>
    <!-- 编号容量标注（标准 1.11「保险丝标注信息统一放于保险丝符号右侧」）：
         编号在上、容量在下，两行左对齐、字号小；无编号不画（不假造名字），
         编号与容量相同时只画一行（见 fuseSymbol.ts#fuseNumberLines）。
         每行再经 `outsideLabelText` 按「外侧文本统一预算」截断 —— 与 svg-export 同一函数/同一预算。
         ⚠️ 文本必须放在 .fuse-node 里、与 preserveAspectRatio="none" 的 svg 做兄弟节点，
         否则会被拉伸变形。 -->
    <span v-if="lines.length" class="fuse-code" :title="lines.join(' ')" :style="codeStyle">
      <span v-for="(line, i) in lines" :key="i" class="fuse-code__line">{{ line }}</span>
    </span>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Node } from '@antv/x6'
import {
  FUSE_GEOMETRY,
  FUSE_LABEL_FONT_SIZE,
  fuseNumberLines,
} from '@/components/nodes/fuseSymbol'
import { resolveGeometry } from '@/components/nodes/symbolElement'
import { resolveFuseColor, useNodeTheme } from '@/stores/nodeTheme'
import { outsideLabelText } from '@/utils/text-fit'

const { symbolOf, tokensOf } = useNodeTheme()

const props = defineProps<{
  node?: Node
  id?: string
  name?: string
  label?: string
}>()

const shape = computed(() => (props.node?.shape || '') as string)
const nodeData = computed(() => (props.node?.getData?.() || {}) as Record<string, any>)

/** 熔丝颜色：主题覆盖优先，其次登记色、节点数据覆盖 */
const spec = computed(() => ({ color: resolveFuseColor(shape.value, nodeData.value) }))

/** 编号容量行：编号取节点名称（回退 label），容量取 rating/pinNumber/current，按 shape 推导；同一则只留一行。
 *  每行再按「外侧文本统一预算」截断（与 svg-export 同一函数/同一预算），保证超长编号两侧可见文字一致。 */
const lines = computed(() =>
  fuseNumberLines(nodeData.value, shape.value).map((line) => outsideLabelText(line, FUSE_LABEL_FONT_SIZE)),
)
/** 文字色取 fuse 主题 tokens 的 fontColor，无覆盖时回落规范近黑 */
const codeStyle = computed(() => {
  const tokens = tokensOf('fuse')
  return {
    color: tokens.fontColor ?? '#111827',
    fontFamily: tokens.fontFamily,
    fontSize: `${FUSE_LABEL_FONT_SIZE}px`,
  }
})

/** 几何：节点覆盖 → 项目级重绘 → 内置 sym-fuse；熔丝色走 currentColor，无需 vars */
const symbol = computed(() =>
  resolveGeometry(nodeData.value.symbol ?? symbolOf('fuse'), FUSE_GEOMETRY),
)
</script>

<style scoped>
.fuse-node {
  position: relative;
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: transparent;
  cursor: move;
  user-select: none;
  /* 不设 overflow:hidden —— 编号容量标注画在符号右侧（框外），裁掉就没法看 */
}

.fuse-svg {
  width: 100%;
  height: 100%;
  display: block;
}

/* 编号容量：位于符号右侧、垂直居中；两行左对齐（与 TerminalNode 的 .terminal-code 同写法） */
.fuse-code {
  position: absolute;
  left: 100%;
  top: 50%;
  transform: translateY(-50%);
  margin-left: 4px;
  line-height: 1.15;
  text-align: left;
  white-space: nowrap;
  pointer-events: none;
}

.fuse-code__line {
  display: block;
}
</style>
