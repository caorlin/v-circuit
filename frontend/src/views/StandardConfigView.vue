<script setup lang="ts">
import { computed, ref } from 'vue'
import type { Component } from 'vue'
import type { Node } from '@antv/x6'
import { Alert, Button, Empty, InputNumber, message, Popconfirm, Select, Tag } from 'ant-design-vue'
import { resetAllStandard, resetFuseStyle, resetStandard } from '@/api/standardController'
import { useProjectStore } from '@/stores/project'
import {
  awaitPendingFuseColorSave,
  awaitPendingShapeStyleSave,
  refreshProjectStandard,
  saveFuseColorNow,
  saveShapeStyleNow,
} from '@/stores/standardSync'
import { toLongParam } from '@/utils/json'
import {
  DEFAULT_NODE_THEME,
  FONT_FAMILY_OPTIONS,
  FUSE_COLOR_LABELS,
  THEME_SHAPE_META,
  WIRE_STYLE_KEY,
  resolveFuseColor,
  resolveWireWidths,
  useNodeTheme,
} from '@/stores/nodeTheme'
import type { ShapeTokens } from '@/stores/nodeTheme'
import { PT_TO_UNIT } from '@/constants/units'
import type { EditableSymbol } from '@/components/nodes/symbolRegistry'
import { editableSymbolOfShape } from '@/components/nodes/symbolRegistry'
import SymbolEditorModal from '@/components/symbol-editor/SymbolEditorModal.vue'
import ComponentNode from '@/components/nodes/ComponentNode.vue'
import IncompleteComponentNode from '@/components/nodes/IncompleteComponentNode.vue'
import FuseBoxNode from '@/components/nodes/FuseBoxNode.vue'
import FuseNode from '@/components/nodes/FuseNode.vue'
import GroundNode from '@/components/nodes/GroundNode.vue'
import TerminalNode from '@/components/nodes/TerminalNode.vue'
import ElementPlugNode from '@/components/nodes/ElementPlugNode.vue'
import JumpCanNode from '@/components/nodes/JumpCanNode.vue'
import JumpLinNode from '@/components/nodes/JumpLinNode.vue'
import TwistedPairNode from '@/components/nodes/TwistedPairNode.vue'
import HarnessNode from '@/components/nodes/HarnessNode.vue'
import { HARNESS_DEFAULT_LABELS } from '@/components/nodes/harnessPorts'
import RelayNode from '@/components/nodes/RelayNode.vue'

/**
 * 节点样式配置页：编辑「当前项目」的节点样式（形状 tokens / 熔丝色 / 重绘几何）。
 *
 * <p>样式按项目隔离：顶部项目下拉切换项目时，本页预览与已打开的电路图画布一起
 * 换成该项目的样式（{@code stores/nodeTheme} 的项目分桶）；未选项目时不可编辑。
 *
 * <p>预览区直接渲染真实节点组件，与画布、SVG 导出消费同一份主题，改动即时生效；
 * 「是否已重绘」由 `GET /standard/detail/{projectId}` 的服务端行与本地项目覆盖合并判定，
 * 样式本身的编辑与保存仍走浏览器本地（后端 save/reset 接口就绪后再整体切到服务端）。
 *
 * @author zyj
 * @date 2026/9/20
 */
const FUSES_KEY = '__fuse_colors__'

const projectStore = useProjectStore()
const currentProject = computed(() => projectStore.currentProject)
const currentProjectName = computed(() => currentProject.value?.projectName ?? '')

const theme = useNodeTheme()
const selectedKey = ref<string>('circuit-component')
const isFuses = computed(() => selectedKey.value === FUSES_KEY)
/** 连线面板：不是节点形状，走同一套 tokens 读写与保存链路 */
const isWire = computed(() => selectedKey.value === WIRE_STYLE_KEY)

/** 当前选中形状的元信息与 tokens */
const meta = computed(() => THEME_SHAPE_META.find((m) => m.key === selectedKey.value))
const tokens = computed<ShapeTokens>(() => theme.tokensOf(selectedKey.value))
const dirty = computed(() => !isFuses.value && theme.isShapeDirty(selectedKey.value))

function hasField(field: keyof ShapeTokens): boolean {
  return !!meta.value?.fields.includes(field)
}

/** 字段展示名 */
const FIELD_LABELS: Record<keyof ShapeTokens, string> = {
  fill: '填充色',
  stroke: '线条/边框色',
  strokeWidth: '描边宽 (px)',
  rx: '圆角 (px)',
  fontColor: '文字色',
  fontSize: '字号 (px)',
  fontWeight: '字重',
  fontFamily: '字体',
  outerWidth: '外径 (pt)',
  innerWidth: '内径 (pt)',
}

/** 字重可选项 */
const weightOptions = [
  { value: 300, label: '细体 300' },
  { value: 400, label: '常规 400' },
  { value: 500, label: '中等 500' },
  { value: 600, label: '半粗 600' },
  { value: 700, label: '加粗 700' },
]

function setColor(field: 'fill' | 'stroke' | 'fontColor', value: string) {
  theme.setTokens(selectedKey.value, { [field]: value })
}

function setNum(field: 'strokeWidth' | 'rx' | 'fontSize' | 'fontWeight', value: number | undefined) {
  // 清空输入时回落默认值，避免把 undefined 存进样式
  const fallback = (DEFAULT_NODE_THEME[selectedKey.value] ?? {})[field]
  theme.setTokens(selectedKey.value, { [field]: value ?? fallback })
}

/** 字段失焦才保存：输入过程只改本地（即时换肤），一次改动只打一次服务端 */
function saveShapeStyle() {
  void saveShapeStyleNow(selectedKey.value)
}

/** 字体是整栈值，单独一个 setter（不参与数字回落逻辑） */
function setFontFamily(value: string) {
  theme.setTokens(selectedKey.value, { fontFamily: value })
}

/**
 * 连线外径/内径（pt）：清空输入回落默认值；压外径时同步收内径。
 *
 * <p>面板字段是 **pt**，而 {@link resolveWireWidths} 返回的是**画布单位**（1 单位 = 0.25mm），
 * 两边直接比大小会把 1.13（单位）当成 1.13pt 去和外径比较 —— 用户改外径时会莫名改掉内径。
 * 这里先把内径折回 pt 再比，保证「内径 < 外径」这条约束在 pt 口径下成立
 * （画布按它识别双色线主/副边）。
 */
function setWireWidth(field: 'outerWidth' | 'innerWidth', value: number | undefined) {
  const next = value ?? DEFAULT_NODE_THEME[WIRE_STYLE_KEY]?.[field]
  const patch: ShapeTokens = { [field]: next }
  if (field === 'outerWidth' && typeof next === 'number') {
    const innerPt = resolveWireWidths().inner / PT_TO_UNIT
    if (innerPt >= next) patch.innerWidth = Math.max(0.2, Number((next - 0.1).toFixed(2)))
  }
  theme.setTokens(WIRE_STYLE_KEY, patch)
}

/** 预览：直接渲染真实节点组件（与画布同一实现，样式改动即时可见） */
function fakeNode(data: Record<string, unknown> = {}, shape = ''): Node {
  // 预览只需要组件读到的最小 Node 面（shape / getData）
  return { shape, getData: () => ({ ...data }) } as unknown as Node
}

const PREVIEW_COMPONENTS: Record<string, unknown> = {
  'circuit-component': ComponentNode,
  'circuit-power-box': ComponentNode,
  'circuit-component-incomplete': IncompleteComponentNode,
  fuse_box: FuseBoxNode,
  'circuit-ground': GroundNode,
  'circuit-terminal': TerminalNode,
  'circuit-element-plug': ElementPlugNode,
  'circuit-jump-can': JumpCanNode,
  'circuit-jump-lin': JumpLinNode,
  'circuit-twisted': TwistedPairNode,
  'circuit-relay': RelayNode,
  'circuit-power': HarnessNode,
}

const PREVIEW_PROPS: Record<string, Record<string, unknown>> = {
  'circuit-component': { name: '主模块' },
  'circuit-power-box': { name: '电源框', type: 'power' },
  'circuit-component-incomplete': { name: '主模块' },
  fuse_box: { name: '保险丝盒' },
  'circuit-ground': { data: { name: 'GND' } },
  'circuit-terminal': { id: 'CN08《IP69' },
  // 新增符号：预览带一个示例名称，便于看清编号/说明文字的落位（无名称时回退默认文案）
  'circuit-element-plug': { node: fakeNode({ name: 'CN04-1' }, 'circuit-element-plug') },
  'circuit-jump-can': { node: fakeNode({ name: '至CAN-B' }, 'circuit-jump-can') },
  'circuit-jump-lin': { node: fakeNode({ name: '至LIN-A' }, 'circuit-jump-lin') },
  'circuit-twisted': {},
  // 继电器的器件名画在几何里（RELAY_SYMBOL_LABEL），组件不读 props.name
  'circuit-relay': {},
  // 电源节点按默认线号集合预览（30x 常电 + IGx 点火）；克隆一份，避免预览改动污染常量数组
  'circuit-power': { node: fakeNode({ labels: [...HARNESS_DEFAULT_LABELS] }) },
}

const previewComp = computed(() => PREVIEW_COMPONENTS[selectedKey.value] as Component)
const previewProps = computed(() => PREVIEW_PROPS[selectedKey.value] ?? {})
const previewSize = computed(() => {
  const size = meta.value?.preview
  return size ? { width: `${size.width}px`, height: `${size.height}px` } : {}
})

/** 连线面板预览取值（与画布同一口径） */
const wireWidths = computed(() => resolveWireWidths())

/** 熔丝色行（登记形状 × 展示名 × 预览用假节点） */
const fuseRows = Object.keys(FUSE_COLOR_LABELS).map((shape) => ({
  shape,
  label: FUSE_COLOR_LABELS[shape] ?? shape,
  fake: fakeNode({}, shape),
}))

function setFuseColor(shape: string, value: string) {
  theme.setFuseColor(shape, value)
}

/** 熔丝色取色器失焦才保存 */
function saveFuseColor(shape: string) {
  void saveFuseColorNow(shape)
}

/** 熔丝色恢复：清服务端该形状的熔丝色行 + 本地覆盖，再重拉对齐（回到登记默认色） */
async function resetFuseRow(shape: string) {
  const projectId = toLongParam(projectStore.currentProjectId)
  if (projectId == null) {
    message.warning('请先选择项目')
    return
  }
  try {
    // 先等失焦触发的保存落地，避免它晚于重置到达又把行写回来
    await awaitPendingFuseColorSave(shape)
    await resetFuseStyle({
      projectId: projectId as number,
      fuseKey: shape,
    } as API.resetFuseStyleParams)
    theme.resetFuseColor(shape)
    await refreshProjectStandard()
    message.success('已恢复登记默认色')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '恢复失败')
  }
}

/* --------------------------- 符号重绘编辑器 --------------------------- */

const symbolEditorOpen = ref(false)
const editingSymbol = ref<EditableSymbol>()

/** 形状面板的重绘目标（保险丝盒/线束等不可重绘形状为 undefined，隐藏入口） */
const shapeSymbolTarget = computed(() =>
  isFuses.value ? undefined : editableSymbolOfShape(selectedKey.value),
)
/** 熔丝色面板的几何入口：各额定电流保险丝共用同一份 'fuse' 几何 */
const fuseSymbolTarget = computed(() => (isFuses.value ? editableSymbolOfShape('fuse_10a') : undefined))

function openSymbolEditor(target: EditableSymbol | undefined) {
  if (!target) return
  editingSymbol.value = target
  symbolEditorOpen.value = true
}

/** 全部恢复默认：先清服务端该项目标准（三表行），再清本地覆盖并与服务端对齐 */
async function resetAllStandardConfig() {
  const projectId = toLongParam(projectStore.currentProjectId)
  if (projectId == null) {
    message.warning('请先选择项目')
    return
  }
  try {
    await resetAllStandard({ projectId: projectId as number } as API.resetAllStandardParams)
    theme.resetAll()
    await refreshProjectStandard()
    message.success('已恢复该项目全部默认标准')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '恢复失败')
  }
}

/* --------------------------- 恢复该节点默认 --------------------------- */

/** 该形状对应的登记符号（保险丝盒/线束不在登记表里，服务端也没有它们的标准行） */
const nodeResetTarget = computed(() => editableSymbolOfShape(selectedKey.value))
const resettingNode = ref(false)

/** 可恢复：本地样式改过，或该节点存在重绘/服务端行 */
const canResetNode = computed(
  () => dirty.value || (!!nodeResetTarget.value && isRedrawn(nodeResetTarget.value.key)),
)

/**
 * 恢复该节点默认：服务端一次清掉该节点的形状样式与重绘几何（resetStandard），
 * 本地同步清 tokens 与几何覆盖后再重拉对齐。
 */
async function resetNodeDefault() {
  const projectId = toLongParam(projectStore.currentProjectId)
  if (projectId == null) {
    message.warning('请先选择项目')
    return
  }
  const target = nodeResetTarget.value
  resettingNode.value = true
  try {
    // 先等失焦触发的保存落地，避免它晚于重置到达又把行写回来
    await awaitPendingShapeStyleSave(selectedKey.value)
    if (target) {
      await resetStandard({
        projectId: projectId as number,
        symbolKey: target.key,
      } as API.resetStandardParams)
    }
    theme.resetShape(selectedKey.value)
    if (target) {
      theme.resetSymbol(target.key)
    } else {
      // 保险丝盒/线束不在 resetStandard 的 symbolKey 白名单里，用空差集覆盖掉服务端样式行
      await saveShapeStyleNow(selectedKey.value)
    }
    await refreshProjectStandard()
    message.success('已恢复该节点默认')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '恢复失败')
  } finally {
    resettingNode.value = false
  }
}

/* --------------------------- 已重绘标记（服务端 + 本地） --------------------------- */

/** 是否已重绘：服务端标准明细行或本地覆盖任一命中（服务端行已并入项目样式） */
function isRedrawn(key: string | undefined): boolean {
  return !!key && (!!theme.symbolOf(key) || theme.serverSymbolKeys().has(key))
}

/** 标记来源（悬浮提示）：服务端没有该行时，说明只是本地改动 */
function redrawnSource(key: string | undefined): string | undefined {
  if (!key) return undefined
  return theme.serverSymbolKeys().has(key)
    ? '服务端已重绘'
    : '本地已重绘（服务端无此行）'
}
</script>

<template>
  <div class="standard-config-page">
    <div class="standard-config-page__toolbar">
      <h2 class="standard-config-page__title">标准配置</h2>
      <div v-if="currentProjectName" class="standard-config-page__project">
        当前项目：<span class="standard-config-page__project-name">{{ currentProjectName }}</span>
      </div>
    </div>

    <Empty
      v-if="!currentProject"
      description="请先在右上角选择项目，节点样式按项目保存"
      class="standard-config-page__empty"
    />

    <template v-else>
      <Alert
        class="style-editor__notice"
        type="info"
        show-icon
        message="节点样式与连线规格按项目保存，修改即时作用于已打开的电路图画布与导出；切换右上角项目即切换到该项目样式。"
      />

      <div class="style-editor">
        <!-- 左侧：形状清单 -->
        <div class="style-editor__nav">
          <button
            v-for="item in THEME_SHAPE_META"
            :key="item.key"
            class="style-editor__nav-item"
            :class="{ 'style-editor__nav-item--active': selectedKey === item.key }"
            type="button"
            @click="selectedKey = item.key"
          >
            {{ item.label }}
            <span
              v-if="isRedrawn(editableSymbolOfShape(item.key)?.key)"
              class="style-editor__nav-dot"
              :title="redrawnSource(editableSymbolOfShape(item.key)?.key)"
            />
          </button>
          <div class="style-editor__nav-divider" />
          <button
            class="style-editor__nav-item"
            :class="{ 'style-editor__nav-item--active': isWire }"
            type="button"
            @click="selectedKey = WIRE_STYLE_KEY"
          >
            连线
          </button>
          <button
            class="style-editor__nav-item"
            :class="{ 'style-editor__nav-item--active': isFuses }"
            type="button"
            @click="selectedKey = '__fuse_colors__'"
          >
            保险丝熔丝色
            <span
              v-if="isRedrawn('fuse')"
              class="style-editor__nav-dot"
              :title="redrawnSource('fuse')"
            />
          </button>
        </div>

        <!-- 右侧：预览 + 字段 -->
        <div class="style-editor__main">
          <template v-if="!isFuses && meta">
            <div class="style-editor__stage">
              <div class="style-editor__stage-item" :style="previewSize">
                <component :is="previewComp" v-bind="previewProps" />
              </div>
            </div>

            <div class="style-editor__fields">
              <div v-if="hasField('fill')" class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.fill }}</span>
                <label class="style-editor__color">
                  <input
                    type="color"
                    :value="tokens.fill ?? '#ffffff'"
                    @input="(e: Event) => setColor('fill', (e.target as HTMLInputElement).value)"
                    @blur="saveShapeStyle"
                  />
                  <span class="style-editor__color-hex vc-mono">{{ tokens.fill }}</span>
                </label>
              </div>
              <div v-if="hasField('stroke')" class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.stroke }}</span>
                <label class="style-editor__color">
                  <input
                    type="color"
                    :value="tokens.stroke ?? '#000000'"
                    @input="(e: Event) => setColor('stroke', (e.target as HTMLInputElement).value)"
                    @blur="saveShapeStyle"
                  />
                  <span class="style-editor__color-hex vc-mono">{{ tokens.stroke }}</span>
                </label>
              </div>
              <div v-if="hasField('strokeWidth')" class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.strokeWidth }}</span>
                <InputNumber
                  :value="tokens.strokeWidth"
                  :min="0"
                  :max="10"
                  :step="0.5"
                  style="width: 120px"
                  @change="(v) => setNum('strokeWidth', v as number | undefined)"
                  @blur="saveShapeStyle"
                />
              </div>
              <div v-if="hasField('rx')" class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.rx }}</span>
                <InputNumber
                  :value="tokens.rx"
                  :min="0"
                  :max="24"
                  :step="1"
                  style="width: 120px"
                  @change="(v) => setNum('rx', v as number | undefined)"
                  @blur="saveShapeStyle"
                />
              </div>
              <div v-if="hasField('fontColor')" class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.fontColor }}</span>
                <label class="style-editor__color">
                  <input
                    type="color"
                    :value="tokens.fontColor ?? '#000000'"
                    @input="(e: Event) => setColor('fontColor', (e.target as HTMLInputElement).value)"
                    @blur="saveShapeStyle"
                  />
                  <span class="style-editor__color-hex vc-mono">{{ tokens.fontColor }}</span>
                </label>
              </div>
              <div v-if="hasField('fontSize')" class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.fontSize }}</span>
                <InputNumber
                  :value="tokens.fontSize"
                  :min="6"
                  :max="24"
                  :step="0.5"
                  style="width: 120px"
                  @change="(v) => setNum('fontSize', v as number | undefined)"
                  @blur="saveShapeStyle"
                />
              </div>
              <div v-if="hasField('fontWeight')" class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.fontWeight }}</span>
                <Select
                  :value="tokens.fontWeight"
                  :options="weightOptions"
                  style="width: 140px"
                  @change="(v) => setNum('fontWeight', v as number)"
                  @blur="saveShapeStyle"
                />
              </div>
              <div v-if="hasField('fontFamily')" class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.fontFamily }}</span>
                <Select
                  :value="tokens.fontFamily"
                  :options="FONT_FAMILY_OPTIONS"
                  style="width: 220px"
                  @change="(v) => setFontFamily(v as string)"
                  @blur="saveShapeStyle"
                />
              </div>
            </div>

            <div class="style-editor__actions">
              <template v-if="shapeSymbolTarget">
                <Button @click="openSymbolEditor(shapeSymbolTarget)">重绘符号</Button>
                <Tag
                  v-if="isRedrawn(shapeSymbolTarget.key)"
                  color="purple"
                  :title="redrawnSource(shapeSymbolTarget.key)"
                >
                  已重绘
                </Tag>
              </template>
              <Button :loading="resettingNode" :disabled="!canResetNode" @click="resetNodeDefault">
                恢复该节点默认
              </Button>
              <Popconfirm
                title="确认恢复当前项目的全部默认样式？服务端与本地改动（形状样式、熔丝色、重绘几何）都会被重置。"
                ok-text="全部恢复"
                cancel-text="取消"
                @confirm="resetAllStandardConfig"
              >
                <Button danger>全部恢复默认</Button>
              </Popconfirm>
            </div>
          </template>

          <!-- 连线面板：外径 / 内径（pt） -->
          <template v-else-if="isWire">
            <div class="style-editor__stage">
              <svg
                class="wire-config__preview"
                viewBox="0 0 320 96"
                role="img"
                aria-label="连线线宽预览：上为单色线，下为双色线"
              >
                <text x="4" y="12" class="wire-config__text">
                  单色线 · 外径 {{ wireWidths.outer }} pt
                </text>
                <line
                  x1="4"
                  y1="30"
                  x2="316"
                  y2="30"
                  stroke="#111827"
                  :stroke-width="wireWidths.outer"
                  stroke-linecap="round"
                />
                <text x="4" y="60" class="wire-config__text">
                  双色线 · 外径 {{ wireWidths.outer }} pt / 内径 {{ wireWidths.inner }} pt
                </text>
                <line
                  x1="4"
                  y1="80"
                  x2="316"
                  y2="80"
                  stroke="#111827"
                  :stroke-width="wireWidths.outer"
                  stroke-linecap="round"
                />
                <line
                  x1="4"
                  y1="80"
                  x2="316"
                  y2="80"
                  stroke="#dc2626"
                  :stroke-width="wireWidths.inner"
                  stroke-linecap="round"
                />
              </svg>
            </div>

            <div class="style-editor__fields">
              <div class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.outerWidth }}</span>
                <InputNumber
                  :value="wireWidths.outer"
                  :min="0.2"
                  :max="10"
                  :step="0.1"
                  style="width: 120px"
                  @change="(v) => setWireWidth('outerWidth', v as number | undefined)"
                  @blur="saveShapeStyle"
                />
              </div>
              <div class="style-editor__field">
                <span class="style-editor__field-label">{{ FIELD_LABELS.innerWidth }}</span>
                <InputNumber
                  :value="wireWidths.inner"
                  :min="0.2"
                  :max="Math.max(0.2, wireWidths.outer - 0.1)"
                  :step="0.1"
                  style="width: 120px"
                  @change="(v) => setWireWidth('innerWidth', v as number | undefined)"
                  @blur="saveShapeStyle"
                />
              </div>
            </div>

            <p class="fuse-colors__hint">
              外径即单色线的线宽，也是双色线的外层色线宽；内径是双色线中间的芯线线宽，须小于外径
              （画布按粗细识别内外层，改小外径会自动收内径）。单位 pt，与画布坐标系 1:1；
              改动即时作用于已打开的电路图画布与 SVG 导出。
            </p>

            <div class="style-editor__actions">
              <Button :loading="resettingNode" :disabled="!canResetNode" @click="resetNodeDefault">
                恢复连线默认
              </Button>
              <Popconfirm
                title="确认恢复当前项目的全部默认样式？服务端与本地改动（形状样式、熔丝色、重绘几何）都会被重置。"
                ok-text="全部恢复"
                cancel-text="取消"
                @confirm="resetAllStandardConfig"
              >
                <Button danger>全部恢复默认</Button>
              </Popconfirm>
            </div>
          </template>

          <!-- 熔丝色面板 -->
          <template v-else>
            <p class="fuse-colors__hint">
              各额定电流保险丝的熔丝带颜色（默认取官方符号库登记色，改动即时反映到画布与导出）。
            </p>
            <div class="fuse-colors__grid">
              <div v-for="row in fuseRows" :key="row.shape" class="fuse-colors__row">
                <div class="fuse-colors__preview">
                  <FuseNode :node="row.fake" />
                </div>
                <span class="fuse-colors__label">{{ row.label }}</span>
                <label class="style-editor__color">
                  <input
                    type="color"
                    :value="resolveFuseColor(row.shape, {})"
                    @input="
                      (e: Event) => setFuseColor(row.shape, (e.target as HTMLInputElement).value)
                    "
                    @blur="saveFuseColor(row.shape)"
                  />
                  <span class="style-editor__color-hex vc-mono">
                    {{ resolveFuseColor(row.shape, {}) }}
                  </span>
                </label>
                <Button
                  v-if="theme.fuseOverrides()[row.shape]"
                  size="small"
                  @click="resetFuseRow(row.shape)"
                >
                  恢复
                </Button>
              </div>
            </div>
            <div class="style-editor__actions">
              <Button @click="openSymbolEditor(fuseSymbolTarget)">重绘熔丝符号</Button>
              <Tag v-if="isRedrawn('fuse')" color="purple" :title="redrawnSource('fuse')">已重绘</Tag>
              <Popconfirm
                title="确认恢复当前项目的全部默认样式？服务端与本地改动（形状样式、熔丝色、重绘几何）都会被重置。"
                ok-text="全部恢复"
                cancel-text="取消"
                @confirm="resetAllStandardConfig"
              >
                <Button danger>全部恢复默认</Button>
              </Popconfirm>
            </div>
          </template>
        </div>
      </div>
    </template>

    <!-- 符号重绘编辑器：生成/移除都直接打服务端接口，这里只负责打开与传目标符号 -->
    <SymbolEditorModal
      v-if="editingSymbol"
      :open="symbolEditorOpen"
      :target="editingSymbol"
      :has-override="!!theme.symbolOf(editingSymbol.key)"
      @update:open="(v: boolean) => (symbolEditorOpen = v)"
    />
  </div>
</template>

<style scoped>
.standard-config-page__toolbar {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}

.standard-config-page__title {
  margin: 0;
  color: var(--vc-text);
  font-size: 20px;
  font-weight: 600;
}

.standard-config-page__title::before {
  content: '';
  display: inline-block;
  width: 4px;
  height: 20px;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--vc-wire-red), var(--vc-wire-blue));
  vertical-align: middle;
  margin-right: 10px;
}

.standard-config-page__project {
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.45));
  font-size: 13px;
}

.standard-config-page__project-name {
  color: var(--vc-primary);
  font-weight: 600;
}

.standard-config-page__empty {
  margin-top: 80px;
}

/* ---------- 节点样式编辑器 ---------- */

.style-editor__notice {
  margin-bottom: 16px;
}

.style-editor {
  display: flex;
  align-items: stretch;
  border: 1px solid var(--vc-border);
  border-radius: 6px;
  overflow: hidden;
}

.style-editor__nav {
  flex: 0 0 168px;
  display: flex;
  flex-direction: column;
  padding: 8px;
  border-right: 1px solid var(--vc-border);
  background: var(--vc-bg-panel-2);
}

.style-editor__nav-item {
  border: none;
  background: transparent;
  text-align: left;
  padding: 8px 12px;
  border-radius: 4px;
  font-size: 13px;
  color: var(--vc-text);
  cursor: pointer;
}

.style-editor__nav-item:hover {
  background: var(--vc-bg-hover);
}

.style-editor__nav-item--active {
  color: var(--vc-primary);
  background: var(--vc-primary-soft);
  font-weight: 600;
}

/* 已重绘标记：清单中一眼看出哪些符号有覆盖（本地或服务端） */
.style-editor__nav-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  margin-left: 6px;
  border-radius: 50%;
  background: #9254de;
  vertical-align: middle;
}

.style-editor__nav-divider {
  height: 1px;
  margin: 8px 4px;
  background: var(--vc-border);
}

.style-editor__main {
  flex: 1 1 auto;
  min-width: 0;
  padding: 16px;
  overflow: auto;
}

/* 预览舞台：方格纸底，真实节点组件按注册尺寸居中渲染 */
.style-editor__stage {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 220px;
  padding: 24px;
  border: 1px solid var(--vc-border);
  border-radius: 6px;
  overflow: auto;
  background-color: #ffffff;
  background-image:
    linear-gradient(90deg, rgba(18, 60, 92, 0.08) 1px, transparent 1px),
    linear-gradient(rgba(18, 60, 92, 0.08) 1px, transparent 1px);
  background-size: 20px 20px;
}

.style-editor__stage-item {
  flex: 0 0 auto;
}

.style-editor__fields {
  margin-top: 16px;
}

.style-editor__field {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}

.style-editor__field-label {
  flex: 0 0 96px;
  color: var(--vc-text);
  font-size: 13px;
}

/* 原生取色控件（antdv 4.2.6 无 ColorPicker）：色块 + 十六进制值 */
.style-editor__color {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
}

.style-editor__color input[type='color'] {
  width: 32px;
  height: 24px;
  padding: 0;
  border: 1px solid var(--vc-border);
  border-radius: 4px;
  background: none;
  cursor: pointer;
}

.style-editor__color input[type='color']::-webkit-color-swatch-wrapper {
  padding: 2px;
}

.style-editor__color input[type='color']::-webkit-color-swatch {
  border: none;
  border-radius: 2px;
}

.style-editor__color-hex {
  font-size: 12px;
  color: var(--vc-text-secondary);
}

.style-editor__actions {
  display: flex;
  gap: 12px;
  margin-top: 16px;
}

/* 连线面板预览：白底 stage 上直接画线，宽度随容器缩放 */
.wire-config__preview {
  width: 100%;
  max-width: 420px;
  height: auto;
}

.wire-config__text {
  fill: #111827;
  font-size: 11px;
}

/* ---------- 熔丝色面板 ---------- */

.fuse-colors__hint {
  margin: 0 0 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.45));
  font-size: 13px;
}

.fuse-colors__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 8px 16px;
}

.fuse-colors__row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border: 1px solid var(--vc-border);
  border-radius: 6px;
}

.fuse-colors__preview {
  flex: 0 0 20px;
  width: 20px;
  height: 32px;
}

.fuse-colors__label {
  flex: 1 1 auto;
  font-size: 13px;
  color: var(--vc-text, #333);
}
</style>
