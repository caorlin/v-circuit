<template>
  <a-modal
    :open="open"
    :title="`重绘符号 · ${target.label}`"
    width="560"
    :footer="null"
    destroy-on-close
    @update:open="(v: boolean) => emit('update:open', v)"
  >
    <div class="sym-editor">
      <!-- 当前生效几何（项目级覆盖，含 AI 生成与服务端下发） -->
      <div class="sym-editor__stage">
        <div class="sym-editor__caption">
          当前生效
          <a-tag v-if="hasOverride" color="purple">已重绘</a-tag>
          <a-tag v-else>内置几何</a-tag>
        </div>
        <div class="sym-editor__canvas">
          <svg :viewBox="preview.viewBox" :style="previewStyle" preserveAspectRatio="xMidYMid meet">
            <component
              v-for="(el, i) in preview.elements"
              :is="el.tag"
              :key="i"
              v-bind="el.attrs"
            >{{ el.text }}</component>
          </svg>
        </div>
      </div>

      <!-- 上传：SVG 本地直转（矢量原样），图片走 AI 生成；生成即保存到项目标准 -->
      <div class="sym-editor__ai">
        <a-button type="primary" block :loading="aiLoading" @click="pickAiFile">
          <template #icon><UploadOutlined /></template>
          上传 SVG / 图片
        </a-button>
        <div v-if="aiFileName" class="sym-editor__ai-file vc-mono" :title="aiFileName">
          {{ aiFileName }}
        </div>

        <!-- SVG 直转结果：确认后再决定用原样矢量还是交给 AI 重画 -->
        <div v-if="svgPreview" class="sym-editor__svg">
          <div class="sym-editor__svg-head">
            <a-tag color="green">SVG 已解析</a-tag>
            <span class="vc-mono">
              {{ svgReport?.geometry.elements.length }} 个图元 ·
              {{ svgReport?.geometry.viewBox.width }}×{{ svgReport?.geometry.viewBox.height }}
            </span>
          </div>
          <div class="sym-editor__canvas sym-editor__canvas--preview">
            <svg :viewBox="svgPreviewViewBox" :style="previewStyle" preserveAspectRatio="xMidYMid meet">
              <component
                v-for="(el, i) in svgPreviewElements"
                :is="el.tag"
                :key="i"
                v-bind="el.attrs"
              >{{ el.text }}</component>
            </svg>
          </div>
          <ul v-if="svgNotes.length" class="sym-editor__svg-notes">
            <li v-for="(note, i) in svgNotes" :key="i">{{ note }}</li>
          </ul>
          <div class="sym-editor__svg-actions">
            <a-button type="primary" :loading="applyingSvg" @click="applySvgDirect">
              直接应用（不走 AI）
            </a-button>
            <a-button :disabled="applyingSvg" @click="regenerateByAi">交给 AI 重画</a-button>
          </div>
        </div>

        <!-- 直转失败：说明原因并保留"交给 AI"这条出口 -->
        <div v-else-if="svgError" class="sym-editor__svg">
          <a-alert type="warning" show-icon :message="svgError" />
          <div class="sym-editor__svg-actions">
            <a-button type="primary" :loading="aiLoading" @click="regenerateByAi">
              交给 AI 重画
            </a-button>
          </div>
        </div>

        <div class="sym-editor__hint">
          SVG 会先在本地按矢量原样解析（不改形状与颜色，零模型调用），确认后可直接应用或交给 AI 重画；
          图片（png / jpg / jpeg / webp / gif / bmp）与 .ai / .pdf 请走 AI：.ai / .pdf 先在 Illustrator 里
          「存储为 → SVG」或「导出为 → PNG」
        </div>
        <input
          ref="fileInput"
          type="file"
          class="sym-editor__ai-input"
          :accept="AI_FILE_ACCEPT"
          @change="onFileChange"
        />
      </div>
    </div>

    <div class="sym-editor__footer">
      <a-popconfirm
        v-if="hasOverride"
        title="确认移除重绘、恢复内置几何？服务端该符号的重绘行也会被清除。"
        ok-text="移除"
        cancel-text="取消"
        @confirm="removeOverride"
      >
        <a-button danger :loading="clearing">移除重绘（恢复内置）</a-button>
      </a-popconfirm>
      <div class="sym-editor__footer-right">
        <a-button type="primary" @click="emit('update:open', false)">关闭</a-button>
      </div>
    </div>
  </a-modal>
</template>

<script setup lang="ts">
/**
 * 符号重绘编辑器（AI 生成）：上传 SVG 或图片，后端调 AI 生成几何。
 *
 * 后端在生成时就已把几何落库，所以这里没有「草稿 → 保存」这一步：
 * 生成成功即重拉项目标准（stores/standardSync）应用到画布与预览。
 * 预览直接读当前生效的覆盖几何（nodeTheme.symbolOf），与画布同一份数据。
 */
import { computed, ref, watch } from 'vue'
import {
  Alert as AAlert,
  Button as AButton,
  Modal as AModal,
  Popconfirm as APopconfirm,
  Tag as ATag,
  message,
} from 'ant-design-vue'
import { UploadOutlined } from '@ant-design/icons-vue'
import { generateStandard, resetStandard } from '@/api/standardController'
import { parseSymbolGeometry, renderGeometry } from '@/components/nodes/symbolElement'
import type { EditableSymbol } from '@/components/nodes/symbolRegistry'
import { symbolVarsOf } from '@/components/nodes/symbolRegistry'
import { resolveFuseColor, useNodeTheme } from '@/stores/nodeTheme'
import { useProjectStore } from '@/stores/project'
import { applyGeometryLocally, refreshProjectStandard } from '@/stores/standardSync'
import { importSvgGeometry, type SvgImportReport } from '@/utils/svg-import'
import { toLongParam } from '@/utils/json'

const theme = useNodeTheme()
const projectStore = useProjectStore()

const props = defineProps<{
  open: boolean
  target: EditableSymbol
  /** 当前项目是否已有该符号的重绘覆盖（含服务端下发） */
  hasOverride: boolean
}>()

const emit = defineEmits<{
  (e: 'update:open', v: boolean): void
}>()

const aiLoading = ref(false)
const clearing = ref(false)
const aiFileName = ref('')
const fileInput = ref<HTMLInputElement>()
/** SVG 本地直转结果（有值时展示「直接应用 / 交给 AI 重画」两个出口） */
const svgReport = ref<SvgImportReport | null>(null)
/** 直转失败原因（失败时仍可把这份文件交给 AI 重画） */
const svgError = ref('')
/** 本次选中的文件，供「交给 AI 重画」复用，不必让用户再选一次 */
const pendingFile = ref<File | null>(null)
const applyingSvg = ref(false)

watch(
  () => props.open,
  (open) => {
    if (open) {
      aiFileName.value = ''
      svgReport.value = null
    }
  },
  { immediate: true },
)

/* ------------------------------ 预览 ------------------------------ */

const vars = computed(() => symbolVarsOf(props.target))
/** 当前生效几何：项目级覆盖（本地或服务端）优先，否则内置；生成/清除后随 store 自动刷新 */
const current = computed(
  () => parseSymbolGeometry(theme.symbolOf(props.target.key)) ?? props.target.builtin,
)
const preview = computed(() => renderGeometry(current.value, vars.value))
/** 保险丝几何的熔丝带用 currentColor，预览注入 10A 登记色示意 */
const previewStyle = computed(() =>
  props.target.key === 'fuse' ? { color: resolveFuseColor('fuse_10a') } : {},
)

/** SVG 直转结果的预览（颜色是实测字面值，不绑主题变量） */
const svgPreview = computed(() =>
  svgReport.value ? renderGeometry(svgReport.value.geometry, {}) : null,
)
const svgPreviewViewBox = computed(() => svgPreview.value?.viewBox ?? '0 0 100 100')
const svgPreviewElements = computed(() => svgPreview.value?.elements ?? [])

/** 直转摘要：把被迫丢弃/改写的项翻成人话逐条列出，避免"静默丢东西" */
const svgNotes = computed<string[]>(() => {
  const report = svgReport.value
  if (!report) return []
  const notes: string[] = []
  if (report.skipped.length) {
    notes.push(
      `跳过不支持的结构：${report.skipped.map((item) => `${item.name}×${item.count}`).join('、')}`,
    )
  }
  if (report.inlinedUses) notes.push(`展开了 ${report.inlinedUses} 处 <use> 引用`)
  if (report.flattenedGroups) notes.push(`合并了 ${report.flattenedGroups} 个分组 <g>`)
  if (report.flattenedSpans) notes.push(`拍平了 ${report.flattenedSpans} 处 <tspan> 多行文字`)
  if (report.unitConversions) notes.push(`${report.unitConversions} 处带单位尺寸换算成了数值`)
  if (report.cssRules) {
    notes.push(
      `<style> 类规则 ${report.cssRules} 条，已展开 ${report.cssProps} 个属性到元素上（Illustrator「样式属性 = CSS」导出）`,
    )
  }
  if (report.styleProps) notes.push(`${report.styleProps} 条 style 拆成了属性`)
  if (report.droppedAttrs) notes.push(`丢弃了 ${report.droppedAttrs} 个无关属性（class/id/data-* 等）`)
  if (report.normalizedValues) notes.push(`${report.normalizedValues} 处取值被净化（去引号、压缩空白）`)
  return notes
})

/* ------------------------------ AI 生成 ------------------------------ */

const AI_FILE_MAX = 50 * 1024 * 1024

/**
 * 后端把分片的 Content-Type 原样包成多模态 Media 交给模型，模型只收 webp/png/jpeg/gif，
 * 所以只开放图片与 SVG（SVG 由前端栅格化）；.ai/.pdf 这类设计源文件不收，也不指望后端解析。
 */
const MODEL_IMAGE_MIME: Record<string, string> = {
  png: 'image/png',
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  webp: 'image/webp',
  gif: 'image/gif',
}

/** 浏览器能解码、模型不收的格式：上传前先在本地转成 PNG */
const CONVERT_TO_PNG_MIME: Record<string, string> = {
  svg: 'image/svg+xml',
  bmp: 'image/bmp',
}

const AI_FILE_EXT_MIME = { ...MODEL_IMAGE_MIME, ...CONVERT_TO_PNG_MIME }

const AI_FILE_ACCEPT = Object.keys(AI_FILE_EXT_MIME)
  .map((ext) => `.${ext}`)
  .join(',')

/** 转 PNG：白底铺满（透明画板会让模型看到反相线稿），长边压到 2048 控制体积 */
async function rasterizeToPng(file: File): Promise<Blob> {
  const url = URL.createObjectURL(file)
  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const el = new Image()
      el.onload = () => resolve(el)
      el.onerror = () => reject(new Error('文件无法解析为图片'))
      el.src = url
    })
    let width = img.naturalWidth
    let height = img.naturalHeight
    if (!width || !height) {
      // SVG 常只带 viewBox 而没有 intrinsic size，退回 viewBox 推算比例
      const box = /viewBox\s*=\s*["']([^"']+)["']/.exec(await file.text())?.[1]
      const parts = box?.trim().split(/[\s,]+/).map(Number) ?? []
      width = parts[2] || 1024
      height = parts[3] || 1024
    }
    const scale = Math.min(1, 2048 / Math.max(width, height))
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(width * scale))
    canvas.height = Math.max(1, Math.round(height * scale))
    const ctx = canvas.getContext('2d')
    if (!ctx) throw new Error('当前浏览器不支持画布渲染')
    ctx.fillStyle = '#ffffff'
    ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(img, 0, 0, canvas.width, canvas.height)
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/png'))
    if (!blob) throw new Error('图片转换失败')
    return blob
  } finally {
    URL.revokeObjectURL(url)
  }
}

/** 模型直出的文本常带 ```json 围栏或前后说明，先截出最外层 {…} 再交给白名单校验 */
function unwrapGeometryText(raw: unknown): unknown {
  if (typeof raw !== 'string') return raw
  const start = raw.indexOf('{')
  const end = raw.lastIndexOf('}')
  return start >= 0 && end > start ? raw.slice(start, end + 1) : raw
}

function extOf(name: string): string {
  return name.slice(name.lastIndexOf('.') + 1).toLowerCase()
}

function pickAiFile() {
  fileInput.value?.click()
}

/**
 * 选文件：SVG 先在本地直转（矢量原样、实测色、零模型调用），成功则等用户选
 * 「直接应用」或「交给 AI 重画」；位图直接走 AI。
 */
async function onFileChange(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = '' // 清空以便再次选择同一文件
  if (!file) return
  const ext = extOf(file.name)
  if (!(ext in AI_FILE_EXT_MIME)) {
    message.warning('请上传 SVG 或图片（png / jpg / jpeg / webp / gif / bmp）')
    return
  }
  if (file.size > AI_FILE_MAX) {
    message.warning('文件不能超过 50MB')
    return
  }
  svgReport.value = null
  svgError.value = ''
  pendingFile.value = file
  aiFileName.value = file.name
  if (ext === 'svg') {
    try {
      svgReport.value = importSvgGeometry(await file.text())
      message.success(`已按 SVG 原样解析：${svgReport.value.geometry.elements.length} 个图元`)
      return
    } catch (err) {
      svgError.value = err instanceof Error ? err.message : 'SVG 解析失败'
      return
    }
  }
  await runAiGenerate(file)
}

/** 直接应用直转结果：只改本地项目覆盖（服务端保存待 save/symbol 接口就绪后接上） */
function applySvgDirect() {
  const report = svgReport.value
  if (!report) return
  if (toLongParam(projectStore.currentProjectId) == null) {
    message.warning('请先在顶部选择项目，重绘几何按项目保存')
    return
  }
  applyingSvg.value = true
  try {
    if (!applyGeometryLocally(props.target.key, report.geometry)) {
      message.error('几何未通过白名单校验（原因见控制台），可改用「交给 AI 重画」')
      return
    }
    message.success('已按上传的 SVG 应用，画布、预览与导出同步更新')
    svgReport.value = null
  } finally {
    applyingSvg.value = false
  }
}

/** 交给 AI 重画（SVG 直转失败时的出口，或用户主动选择） */
async function regenerateByAi() {
  const file = pendingFile.value
  if (!file) return
  svgReport.value = null
  svgError.value = ''
  await runAiGenerate(file)
}

/**
 * 后端调 AI 生成几何 → 白名单校验 → 重拉项目标准应用（生成即保存，无草稿步骤）。
 */
async function runAiGenerate(file: File) {
  const ext = extOf(file.name)
  const projectId = toLongParam(projectStore.currentProjectId)
  if (projectId == null) {
    message.warning('请先在顶部选择项目，AI 生成的几何按项目保存')
    return
  }
  aiFileName.value = file.name
  aiLoading.value = true
  const hide = message.loading('AI 正在解析图片并生成几何，请稍候…', 0)
  try {
    const payload: API.StandardSymbolGenerateRequest = {
      symbolKey: props.target.key,
      symbolLabel: props.target.label,
      viewBoxWidth: props.target.builtin.viewBox.width,
      viewBoxHeight: props.target.builtin.viewBox.height,
      // 内置几何随文件交给后端比对结构/线宽/端点，其中 {{stroke}} 等是渲染层占位符
      referenceElements: props.target.builtin.elements,
    }
    const formData = new FormData()
    // 浏览器常不给某些扩展名 MIME，而 MIME 为空时后端构造多模态 Media 会直接抛，按扩展名兜底；
    // SVG/BMP 模型不收，先转成 PNG 再上传
    const uploadFile =
      ext in MODEL_IMAGE_MIME
        ? new File([file], file.name, { type: file.type || MODEL_IMAGE_MIME[ext] })
        : new File([await rasterizeToPng(file)], `${file.name.replace(/\.[^.]+$/, '')}.png`, {
            type: 'image/png',
          })
    formData.append('file', uploadFile)
    formData.append('request', new Blob([JSON.stringify(payload)], { type: 'application/json' }))
    // 生成端点 POST /standard/generate/{projectId}：按接口说明请求体是 { request } 段，文件走 multipart；
    // options 在生成代码中最后展开，用于覆盖 data/headers 并放宽 AI 解析超时（默认 15s 不够）
    const resp = await generateStandard(
      { projectId: projectId as number } as API.generateStandardParams,
      { request: payload },
      { headers: {}, data: formData, timeout: 180000 },
    )
    // 非静默校验：不合规时控制台打印具体原因；AI 产物一律不信任
    const geometry = parseSymbolGeometry(unwrapGeometryText(resp.data))
    if (!geometry) {
      message.error('AI 返回的几何未通过白名单校验，原因见控制台')
      return
    }
    // 后端在生成时已落库，这里重拉项目标准把它应用进来（几何 + 实测样式值回填）
    await refreshProjectStandard()
    message.success('已生成并保存到项目标准，画布已同步更新')
  } catch (err) {
    const raw = err instanceof Error ? err.message : ''
    // 上游报 400 unsupported image 时后端会把原文塞进 message，这里换成可执行的指引
    message.error(
      /unsupported image/i.test(raw)
        ? '模型无法识别该图片格式，请改传 PNG / JPG 后重试'
        : raw || 'AI 生成失败',
    )
  } finally {
    hide()
    aiLoading.value = false
  }
}
/* ------------------------------ 移除重绘 ------------------------------ */

/** 移除重绘：清服务端该符号的行 + 清本地覆盖，再重拉对齐（真正回到内置几何） */
async function removeOverride() {
  const projectId = toLongParam(projectStore.currentProjectId)
  if (projectId == null) {
    message.warning('请先在顶部选择项目')
    return
  }
  clearing.value = true
  try {
    await resetStandard({
      projectId: projectId as number,
      symbolKey: props.target.key,
    } as API.resetStandardParams)
    theme.resetSymbol(props.target.key)
    await refreshProjectStandard()
    message.success('已恢复内置几何')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '移除重绘失败')
  } finally {
    clearing.value = false
  }
}
</script>

<style scoped>
.sym-editor {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sym-editor__stage {
  border: 1px solid var(--vc-border);
  border-radius: 6px;
  padding: 8px;
}

.sym-editor__caption {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.45));
  margin-bottom: 6px;
}

/* 与节点样式配置页同款方格纸底，便于观察线稿 */
.sym-editor__canvas {
  height: 200px;
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: #ffffff;
  background-image:
    linear-gradient(90deg, rgba(18, 60, 92, 0.08) 1px, transparent 1px),
    linear-gradient(rgba(18, 60, 92, 0.08) 1px, transparent 1px);
  background-size: 20px 20px;
  overflow: hidden;
}

.sym-editor__canvas svg {
  width: 100%;
  height: 100%;
}

.sym-editor__ai {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.sym-editor__ai-input {
  display: none;
}

.sym-editor__ai-file {
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.65));
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sym-editor__hint {
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.45));
  line-height: 1.5;
}

/* SVG 直转结果面板：预览 + 丢弃项摘要 + 两个出口 */
.sym-editor__svg {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 6px;
  padding: 10px;
  border: 1px solid var(--vc-border);
  border-radius: 6px;
}

.sym-editor__svg-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.65));
}

.sym-editor__canvas--preview {
  height: 140px;
  border-radius: 4px;
}

.sym-editor__svg-notes {
  margin: 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.55));
}

.sym-editor__svg-actions {
  display: flex;
  gap: 8px;
}

.sym-editor__footer {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid var(--vc-border);
}

.sym-editor__footer-right {
  margin-left: auto;
  display: flex;
  gap: 8px;
}
</style>
