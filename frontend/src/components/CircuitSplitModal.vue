<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  Alert,
  Button,
  Checkbox,
  Input,
  Modal,
  Popconfirm,
  Radio,
  Select,
  Switch,
  Tag,
  message,
} from 'ant-design-vue'
import {
  DeleteOutlined,
  PlusOutlined,
  RobotOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons-vue'
import { applySplit, rollbackSplit, splitPlan, splitPlanByAi } from '@/api/circuitController'
import { toLongParam, type LongId } from '@/utils/json'

/**
 * 电路图拆分弹窗：一切换图都在后端（`/circuit/split/*` 三个接口），前端只做
 * 规则录入 → 预览分区 → 改名与勾选 → 落库 → 按批次回滚。
 *
 * 关键口径（对齐 docs/电路图拆分功能-接口文档.md）：
 * - `plan` 读库里的 diagram_json，不读画布 → 打开弹窗前调用方必须先保存画布；
 * - `apply` 只认 nodeIds/edgeIds，后端按 id 重切（跨区端子、坐标平移都由后端保证）；
 * - `splitGroup` 前端生成 UUID，才能「撤销这批拆分」；回滚重复调用会 40400；
 * - 电源是**按需**共享的同一个节点 id：只有本区确实有线接在它上面，子图才带上它；
 *   因此「已分组」统计必须按 id 去重（接了电源的图会重复出现同一个 id）；
 * - `droppedEdges`/`droppedEdgeCount` 是「不属于任何分区的线」，必须在预览里提示，
 *   否则用户只能靠肉眼发现拆出来的图少了线（供电束已由后端注入每张图）。
 *
 * 四个策略（`strategy`）共用同一条预览/落库链路，只有前两个需要额外参数：
 * - `KEYWORD` 要关键词规则；`SEMANTIC` 要聚类口径；
 * - `POWER_RAIL`（按供电轨）与 `CONTAINER`（按保险丝盒）**不需要任何参数**，直接预览。
 *
 * 降级：`POWER_RAIL` 找不到可用供电轨、或 `CONTAINER` 找不到圈住元件的盒子时，后端会
 * 改按「线路连接关系」分组并回 `degraded=true` + `degradeReason`。此时 `key` 全是
 * `connected:*`，**必须把原因显示出来**，否则用户会以为策略没生效。
 *
 * AI 计划（`/ai`）默认**只读参考**；点「用这个方案」后它成为落库数据源，点「换回系统方案」撤销：
 * - 它出的是「分哪几组、叫什么、为什么」，切图几何仍由后端确定性执行；
 * - ⚠ **AI 没有「其余元件」兜底组**（确定性策略有），而后端 `applySplit` 只校验参数非空、
 *   不校验覆盖度 → 采纳前必须算 `totalNodes` 与 `droppedEdgeCount` 的缺口并提示，
 *   有缺口时落库前再确认一次，否则漏掉的元件会**静默消失**在产物里；
 * - 默认**影子模式**下 `groups` 仍是确定性结果、AI 计划在 `shadowPlan` 里；关掉影子模式则相反。
 *   所以两侧都看组 key 前缀 `ai:`（后端 `SeedExpander.KEY_PREFIX`）判断谁才是 AI 产出，不猜配置；
 * - `/ai` 是**同步**端点，模型延迟可能数十秒 → 必须显式放大超时（见 `AI_TIMEOUT_MS`）。
 */
const props = defineProps<{
  open: boolean
  diagramId: LongId
  projectId: LongId
  /** 源图名，仅用于弹窗副标题 */
  sourceName?: string
}>()

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void
  (e: 'split-done', ids: LongId[]): void
}>()

const MAX_RULES = 10
const MAX_PARTS = 20
const MAX_NAME = 200
/**
 * `/ai` 是**同步**端点，模型延迟可能数十秒（后端超时 120s）。
 * 请求层默认只有 15s，不改大就会「前端先断、后端还在跑并落审计」，所以这里显式放大；
 * 必须大于后端 120s，让后端先降级返回，而不是前端先 abort。
 */
const AI_TIMEOUT_MS = 150_000

/** 五个策略共用同一条预览/落库链路；POWER_RAIL / CONTAINER 不需要任何额外参数 */
type SplitStrategy = 'KEYWORD' | 'SEMANTIC' | 'POWER_RAIL' | 'CONTAINER' | 'FUNCTION'

const STRATEGY_OPTIONS = [
  { value: 'KEYWORD', label: '按关键词' },
  { value: 'FUNCTION', label: '按功能系统' },
  { value: 'SEMANTIC', label: '自动按回路' },
  { value: 'POWER_RAIL', label: '按供电轨' },
  { value: 'CONTAINER', label: '按保险丝盒' },
]

/** 策略说明（basis 文案与接口文档 §3.8 对应） */
const STRATEGY_LEAD: Record<SplitStrategy, string> = {
  KEYWORD: '你写关键词，系统顺着线路把整条回路收进一张图',
  FUNCTION: '一个功能系统一张图（香氛一张、手机无线充一张），共用元件各图各放一份',
  SEMANTIC: '系统按完整回路自动分组，不会把一条回路切一半',
  POWER_RAIL: '每个回路接在哪条电源线上，就归到那条线的图（同一前缀的轨合成一张）',
  CONTAINER: '保险丝盒里的元件连同它们的下游回路收进一张图，盒子不会散到两张图上',
}

/** 无参数策略的额外说明（都靠后端判定，判不出来就降级） */
const STRATEGY_HINT: Partial<Record<SplitStrategy, string>> = {
  POWER_RAIL: '靠电源节点或供电束判定；两者都没有时会降级为「一条回路一张图」',
  CONTAINER: '图上没有圈住元件的保险丝盒时会降级为「一条回路一张图」',
}

/**
 * 「按功能系统」与「按关键词」填的东西一样（系统名 + 关键词），
 * 差别只在追踪口径：功能系统不会穿过绞接点 / 对插件端子这些公共节点串到别的系统去。
 */
const FUNCTION_HINT =
  '公共的绞接点、对插件端子、保险丝盒只会作为副本带进需要的图，不会顺着它们串到别的系统；没归到任何系统的元件会单独成一张「其余元件」'

const SEMANTIC_OPTIONS = [
  { value: 'auto', label: '自动（推荐）' },
  // 统计的是画布上手工画的线束分组（边 data.harnessId），与改名后的电源节点无关
  { value: 'harness', label: '按手画线束' },
  { value: 'module', label: '按模块码' },
  { value: 'prefix', label: '按元件编号前缀' },
  { value: 'connected', label: '一条回路一张图' },
]

const strategy = ref<SplitStrategy>('KEYWORD')
const semanticStrategy = ref('auto')
const trace = ref(true)
const rules = ref<{ name: string; keywords: string[] }[]>([{ name: '', keywords: [] }])

const plan = ref<API.SplitPlanVO | null>(null)
const checkedKeys = ref<string[]>([])
const nameEdits = ref<Record<string, string>>({})
const planning = ref(false)
const applying = ref(false)
/** 落库成功后的批次信息，用于「撤销这批拆分」 */
const appliedGroup = ref('')
const appliedIds = ref<LongId[]>([])

const isKeyword = computed(() => strategy.value === 'KEYWORD')
/** 「按功能系统」与「按关键词」共用同一份规则输入 */
const isFunction = computed(() => strategy.value === 'FUNCTION')
const needsRules = computed(() => isKeyword.value || isFunction.value)
const isSemantic = computed(() => strategy.value === 'SEMANTIC')
const canPlan = computed(
  () => !planning.value && (!needsRules.value || rules.value.some((r) => r.keywords.length > 0)),
)

/** AI 计划（默认只读参考；点「用这个方案」后成为落库数据源） */
const aiLoading = ref(false)
const aiResult = ref<API.AiSplitPlanVO | null>(null)
const aiIntent = ref('')

/**
 * 落库数据源：`plan` = 确定性预览，`ai` = 采纳的 AI 方案。
 * 两条路共用同一份 `SplitGroupVO`（name/nodeIds/edgeIds），后端 `apply` 无需区分。
 */
type PlanSource = 'plan' | 'ai'
const planSource = ref<PlanSource>('plan')
const usingAi = computed(() => planSource.value === 'ai')

/** 带展示名的分区视图模型（改名只在前端，落库以 parts[].name 为准；清空则回落默认名） */
const groups = computed(() =>
  (activePlan.value?.groups ?? []).map((group) => {
    const key = String(group.key ?? '')
    const edited = nameEdits.value[key]
    return {
      ...group,
      key,
      displayName: (edited ?? '').trim() || group.name || '',
      picked: checkedKeys.value.includes(key),
    }
  }),
)

const pickedGroups = computed(() => groups.value.filter((group) => group.picked))

/** 已分组元件数：按 id 去重（电源会被多张子图重复计入） */
const groupedCount = computed(() => {
  const ids = new Set<string>()
  for (const group of pickedGroups.value) for (const id of group.nodeIds ?? []) ids.add(id)
  return ids.size
})

const unmatchedText = computed(() =>
  (activePlan.value?.unmatchedKeywords ?? []).length
    ? `这些关键词没有匹配到元件：${(activePlan.value?.unmatchedKeywords ?? []).join('、')}`
    : '',
)

/**
 * 未归属导线：这些线两端都不在任何分区里，拆出来后在子图上直接看不到。
 * 后端已把「电源供电束」按共享边注入每张图，仍出现提示的通常是原图里没接元件的浮空线。
 */
const droppedText = computed(() => {
  const edges = activePlan.value?.droppedEdges ?? []
  const count = activePlan.value?.droppedEdgeCount ?? edges.length
  if (!count) return ''
  const sample = edges.slice(0, 3).join('、')
  return `有 ${count} 根线不属于任何分区，拆出来后在子图上看不到${sample ? `（如 ${sample}）` : ''}。请回原图检查这些线两端有没有接元件。`
})

/** 保险丝盒被拆散：只剩已勾选分区里确实有 2 个以上分区时才提示（§3.7） */
const containerWarnings = computed(() =>
  (activePlan.value?.containerConflicts ?? [])
    .map((item) => {
      const keys = (item.groupKeys ?? []).filter((key) => checkedKeys.value.includes(key))
      if (keys.length < 2) return null
      const names = keys.map(
        (key) => groups.value.find((group) => group.key === key)?.displayName ?? key,
      )
      return {
        text: `保险丝盒「${item.containerLabel ?? item.containerId ?? ''}」里的 ${item.nodeCount ?? 0} 个元件会分到 ${names.join('、')} 等 ${keys.length} 张图，每张图各画一份盒子、只框住分到这张图的元件。`,
      }
    })
    .filter((item): item is { text: string } => !!item),
)

/** 降级提示：POWER_RAIL 找不到供电轨 / CONTAINER 找不到盒子时，后端按「线路连接关系」分组 */
const degradedText = computed(() => {
  if (!activePlan.value?.degraded) return ''
  return `${activePlan.value.degradeReason || '本条策略在这张图上不可用'}，已改按「线路连接关系」分组。`
})

/**
 * 哪一侧才是 AI 产出：默认**影子模式**下 `groups` 仍是确定性结果、AI 计划在 `shadowPlan`；
 * 关掉影子模式则相反。两侧都按组 key 前缀 `ai:` 判断（后端 `SeedExpander.KEY_PREFIX`），不猜配置。
 */
function hasAiKeys(groups?: API.SplitGroupVO[]): boolean {
  return (groups ?? []).some((group) => String(group.key ?? '').startsWith('ai:'))
}

const aiPlan = computed(() => {
  const result = aiResult.value
  if (!result) return null
  if (hasAiKeys(result.shadowPlan?.groups)) return result.shadowPlan ?? null
  if (hasAiKeys(result.groups)) return result
  return null
})

/** AI 这次没产出计划（降级 / 空计划） */
const aiDegradedText = computed(() => {
  if (!aiResult.value || aiPlan.value) return ''
  return `AI 这次没给出计划：${aiResult.value.degradeReason || '原因未知'}`
})

const aiUnmatchedText = computed(() => {
  const seeds = aiResult.value?.unmatchedSeeds ?? []
  return seeds.length ? `这些种子没有落到任何分区：${seeds.join('、')}` : ''
})

/** 当前生效的方案：采纳 AI 后就是 AI 方案，否则是确定性预览 */
const activePlan = computed<API.SplitPlanVO | null>(() =>
  usingAi.value ? (aiPlan.value ?? null) : plan.value,
)

/**
 * AI 方案的覆盖缺口（AI 只出种子，**没有**「其余元件」兜底组，漏掉的元件不会进任何子图；
 * 而后端 `applySplit` 只校验参数非空、不校验覆盖度 → 必须在前端算出来并提示）。
 */
const aiCoverage = computed(() => {
  const ai = aiPlan.value
  if (!ai) return null
  const ids = new Set<string>()
  for (const group of ai.groups ?? []) for (const id of group.nodeIds ?? []) ids.add(id)
  const covered = ids.size
  const total = ai.totalNodes ?? covered
  return {
    covered,
    total,
    missedNodes: Math.max(0, total - covered),
    droppedEdges: ai.droppedEdgeCount ?? ai.droppedEdges?.length ?? 0,
  }
})

/** 覆盖度结论：`hasGap` 为真时落库会丢元件/丢线，采纳前必须让用户看见 */
const aiCoverageText = computed(() => {
  const cover = aiCoverage.value
  if (!cover) return ''
  const parts = [`AI 覆盖 ${cover.covered}/${cover.total} 个元件`]
  if (cover.missedNodes > 0) parts.push(`${cover.missedNodes} 个元件没进任何分区`)
  if (cover.droppedEdges > 0) parts.push(`${cover.droppedEdges} 根线没被任何分区接走`)
  return cover.missedNodes > 0 || cover.droppedEdges > 0
    ? `${parts.join('，')} —— 落库后它们不会出现在拆出来的图里，建议改用系统方案或补关键词。`
    : `${parts.join('，')}，覆盖完整。`
})

const aiHasGap = computed(() => {
  const cover = aiCoverage.value
  return !!cover && (cover.missedNodes > 0 || cover.droppedEdges > 0)
})

/** 采纳 AI 方案：把落库数据源切到 AI 分组并默认全选（改名清空，用 AI 给的组名） */
function adoptAiPlan() {
  const ai = aiPlan.value
  if (!ai) return
  planSource.value = 'ai'
  nameEdits.value = {}
  checkedKeys.value = (ai.groups ?? []).map((group) => String(group.key ?? '')).filter(Boolean)
}

/** 放弃 AI 方案：回到确定性预览（勾选按预览结果重新全选，与「预览分区」后一致） */
function dropAiPlan() {
  planSource.value = 'plan'
  nameEdits.value = {}
  checkedKeys.value = (plan.value?.groups ?? [])
    .map((group) => String(group.key ?? ''))
    .filter(Boolean)
}

/** 与当前预览方案的粗略差异（只做提示，不做判断） */
const aiDiffText = computed(() => {
  const ai = aiPlan.value
  if (!ai) return ''
  const count = ai.groups?.length ?? 0
  const base = plan.value?.groups?.length ?? 0
  if (!base) return `AI 给出 ${count} 张图；先点「预览分区」才能与系统方案对比。`
  if (count === base) return `AI 也给出 ${count} 张图，可与系统方案对照看分组口径是否一致。`
  return `AI 给出 ${count} 张图，系统方案是 ${base} 张 —— 口径不同，可据此调整策略。`
})

/**
 * 调 `/ai`：AI 只出「分哪几组 / 叫什么 / 为什么」，切图几何仍由后端确定性执行。
 * 必须显式传超时，否则请求层 15s 会先断（后端还在跑并落审计）。
 */
async function runAiPlan() {
  aiLoading.value = true
  try {
    const res = await splitPlanByAi(
      { diagramId: toLongParam(props.diagramId) as number },
      {
        // 兜底基线策略（不能传 AI_PLAN）。⚠ `AiSplitPlanRequest` **没有 rules 字段**，
        // 传 KEYWORD / FUNCTION 会让后端拿到空规则 → 兜底计划为空（后端「空计划①」分支），
        // 所以这两种带规则的策略都改用 SEMANTIC 作兜底。
        strategy: needsRules.value ? 'SEMANTIC' : strategy.value,
        semanticStrategy: isSemantic.value ? semanticStrategy.value : undefined,
        intent: aiIntent.value.trim() || undefined,
      },
      { timeout: AI_TIMEOUT_MS },
    )
    aiResult.value = res.data ?? null
  } catch (error) {
    aiResult.value = null
    message.error(error instanceof Error ? error.message : 'AI 计划失败')
  } finally {
    aiLoading.value = false
  }
}

function clearAiResult() {
  aiResult.value = null
  // AI 参考没了，采纳状态不能留着（否则下面列表凭空消失）
  if (usingAi.value) dropAiPlan()
}

function addRule() {
  if (rules.value.length >= MAX_RULES) {
    message.warning(`最多 ${MAX_RULES} 条规则`)
    return
  }
  rules.value.push({ name: '', keywords: [] })
}

function removeRule(index: number) {
  rules.value.splice(index, 1)
  if (!rules.value.length) rules.value.push({ name: '', keywords: [] })
}

function toggleGroup(key: string, picked: boolean) {
  const next = new Set(checkedKeys.value)
  if (picked) next.add(key)
  else next.delete(key)
  checkedKeys.value = [...next]
}

function resetResult() {
  plan.value = null
  checkedKeys.value = []
  nameEdits.value = {}
  appliedGroup.value = ''
  appliedIds.value = []
  // 重开弹窗后上一次的 AI 参考不该还挂着；采纳状态一起回到系统方案
  aiResult.value = null
  planSource.value = 'plan'
}

watch(
  () => props.open,
  (open) => {
    if (open) resetResult()
  },
)

/**
 * 换策略（或换 SEMANTIC 的聚类口径）后，上一次的预览结果不再对应当前选择。
 * 不清掉的话，用户切到「按供电轨」却点「拆成 N 张图」，落的会是上一次关键词方案的结果，
 * 而界面上显示的是新策略 —— 静默落错方案，必须清。
 */
watch([strategy, semanticStrategy], () => {
  if (plan.value || aiResult.value) resetResult()
})

/** 按当前策略组装请求：KEYWORD / FUNCTION 带 rules、只有 SEMANTIC 带 semanticStrategy */
function buildBody(): API.SplitPlanRequest {
  if (needsRules.value) {
    return {
      strategy: strategy.value,
      // FUNCTION 不看 trace（公共节点一律不穿透，残余元件恒进「其余元件」）
      trace: isKeyword.value ? trace.value : undefined,
      rules: rules.value
        .filter((rule) => rule.keywords.length > 0)
        .map((rule) => ({ name: rule.name.trim() || undefined, keywords: rule.keywords })),
    }
  }
  if (isSemantic.value) {
    return { strategy: 'SEMANTIC', semanticStrategy: semanticStrategy.value }
  }
  return { strategy: strategy.value }
}

async function runPlan() {
  if (needsRules.value && !canPlan.value) {
    message.warning(isFunction.value ? '请至少填写一个功能系统' : '请至少填写一条带关键词的规则')
    return
  }
  planning.value = true
  try {
    const res = await splitPlan({ diagramId: toLongParam(props.diagramId) as number }, buildBody())
    const data = res.data ?? null
    plan.value = data
    // 重新预览就用这次的结果（否则「已采纳 AI」状态会让下面继续显示旧 AI 分组）
    planSource.value = 'plan'
    checkedKeys.value = (data?.groups ?? []).map((group) => String(group.key ?? ''))
    nameEdits.value = {}
    appliedGroup.value = ''
    appliedIds.value = []
    if (!data?.groups?.length) {
      message.warning(unmatchedText.value || '没有算出可拆分的分区，请换个关键词或改用自动按回路')
    }
  } catch (error) {
    message.error(error instanceof Error ? error.message : '拆分规划失败')
  } finally {
    planning.value = false
  }
}

/**
 * 批次号：apply 时自己生成才能整批回滚（后端为空时也会生成 UUID，但前端就拿不到）。
 * 内网 http 部署不是安全上下文，crypto.randomUUID 不存在，所以要留一条兜底。
 */
function makeBatchId(): string {
  return (
    globalThis.crypto?.randomUUID?.() ??
    `split-${Date.now().toString(16)}-${Math.random().toString(16).slice(2, 10)}`
  )
}

/** AI 方案缺口的二次确认：用户确认才继续落库（后端不会拦，只能前端兜） */
function confirmAiGap(): Promise<boolean> {
  return new Promise((resolve) => {
    Modal.confirm({
      title: 'AI 方案有覆盖缺口',
      content:
        aiCoverageText.value || '部分元件/导线没有进入任何分区，落库后它们不会出现在拆出来的图里。',
      okText: '仍然按 AI 方案拆分',
      cancelText: '返回调整',
      onOk: () => resolve(true),
      onCancel: () => resolve(false),
    })
  })
}

async function confirmApply() {
  // AI 方案有覆盖缺口时先确认一次：后端 apply 不校验覆盖度，漏掉的元件会静默消失
  if (usingAi.value && aiHasGap.value && !(await confirmAiGap())) return
  const parts: API.SplitPart[] = pickedGroups.value.map((group) => ({
    name: group.displayName.trim(),
    nodeIds: group.nodeIds,
    edgeIds: group.edgeIds,
  }))
  if (!parts.length) {
    message.warning('请至少保留一张图')
    return
  }
  if (parts.length > MAX_PARTS) {
    message.warning(`一次最多拆成 ${MAX_PARTS} 张图`)
    return
  }
  if (parts.some((part) => !part.name)) {
    message.warning('分区名称不能为空')
    return
  }
  applying.value = true
  try {
    const splitGroup = makeBatchId()
    const res = await applySplit(
      { projectId: toLongParam(props.projectId) as number },
      {
        sourceDiagramId: toLongParam(props.diagramId) as number,
        splitGroup,
        parts,
      },
    )
    // 雪花 id 由请求层保留为字符串，不做 Number() 转换
    const ids = (res.data ?? []) as unknown as LongId[]
    appliedGroup.value = splitGroup
    appliedIds.value = ids
    message.success(`已拆成 ${ids.length} 张图，可在电路图列表查看`)
    emit('split-done', ids)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '拆分保存失败')
  } finally {
    applying.value = false
  }
}

async function undoApply() {
  if (!appliedGroup.value) return
  applying.value = true
  try {
    await rollbackSplit(
      { projectId: toLongParam(props.projectId) as number },
      { splitGroup: appliedGroup.value },
    )
    message.success('已撤销这批拆分')
    appliedGroup.value = ''
    appliedIds.value = []
  } catch (error) {
    message.error(error instanceof Error ? error.message : '撤销失败')
  } finally {
    applying.value = false
  }
}

function close() {
  emit('update:open', false)
}
</script>

<template>
  <Modal
    :open="open"
    title="拆分电路图"
    width="880px"
    :footer="null"
    :mask-closable="false"
    @update:open="(value: boolean) => emit('update:open', value)"
  >
    <div class="split-modal">
      <p class="split-modal__lead">
        把「{{ props.sourceName || '当前电路图' }}」按系统拆成多张图：{{
          STRATEGY_LEAD[strategy]
        }}。原图保持不变。
      </p>

      <div class="split-modal__row">
        <Radio.Group
          v-model:value="strategy"
          :options="STRATEGY_OPTIONS"
          option-type="button"
          size="small"
        />
        <template v-if="isKeyword">
          <label class="split-modal__switch">
            <Switch v-model:checked="trace" size="small" />
            顺着线路追到电源/搭铁
          </label>
          <span class="split-modal__hint">关掉后没有命中的元件会被丢掉</span>
        </template>
        <Select
          v-else-if="isSemantic"
          v-model:value="semanticStrategy"
          :options="SEMANTIC_OPTIONS"
          size="small"
          style="width: 180px"
        />
      </div>
      <span v-if="STRATEGY_HINT[strategy]" class="split-modal__hint">{{
        STRATEGY_HINT[strategy]
      }}</span>
      <span v-if="isFunction" class="split-modal__hint">{{ FUNCTION_HINT }}</span>

      <div v-if="needsRules" class="split-modal__rules">
        <div v-for="(rule, index) in rules" :key="index" class="split-modal__rule">
          <Input
            v-model:value="rule.name"
            :maxlength="100"
            :placeholder="
              isFunction ? '这个功能系统叫什么，如：香氛系统' : '这张图叫什么（留空自动取名）'
            "
            style="width: 220px"
          />
          <Select
            v-model:value="rule.keywords"
            mode="tags"
            :placeholder="
              isFunction
                ? '属于这个系统的元件关键词，如：香氛、香氛发生器'
                : '元件编号或名称关键词，回车分隔'
            "
            style="flex: 1 1 auto"
          />
          <Button
            type="text"
            size="small"
            title="删除该条规则"
            aria-label="删除该条规则"
            :disabled="rules.length === 1"
            @click="removeRule(index)"
          >
            <template #icon><DeleteOutlined /></template>
          </Button>
        </div>
        <div class="split-modal__row">
          <Button size="small" @click="addRule">
            <template #icon><PlusOutlined /></template>
            {{ isFunction ? '加一个系统' : '加一条规则' }}
          </Button>
          <Button type="primary" size="small" :loading="planning" @click="runPlan">
            <template #icon><ThunderboltOutlined /></template>
            预览分区
          </Button>
        </div>
      </div>
      <div v-else class="split-modal__row">
        <Button type="primary" size="small" :loading="planning" @click="runPlan">
          <template #icon><ThunderboltOutlined /></template>
          预览分区
        </Button>
      </div>

      <!-- AI 轻量参考：只出「分哪几组 / 叫什么 / 为什么」，切图仍由后端确定性执行，不影响下面的勾选与落库 -->
      <div class="split-modal__row">
        <Input
          v-model:value="aiIntent"
          :placeholder="
            isFunction
              ? '想让 AI 怎么拆？可留空（如：香氛系统和手机无线充各一张图）'
              : '想让 AI 怎么拆？可留空（如：按保险丝盒拆）'
          "
          :maxlength="100"
          size="small"
          style="flex: 1 1 260px"
        />
        <Button size="small" :loading="aiLoading" @click="runAiPlan">
          <template #icon><RobotOutlined /></template>
          AI 试试
        </Button>
        <Button v-if="aiResult" type="text" size="small" @click="clearAiResult">清除</Button>
      </div>

      <div v-if="aiResult" class="split-modal__ai">
        <div class="split-modal__ai-head">
          <span>AI 计划（默认仅供参考；点「用这个方案」后下面的分区与落库就用它）</span>
          <span v-if="aiResult.provenance?.model" class="split-modal__hint">
            模型 {{ aiResult.provenance.model }}
          </span>
        </div>
        <Alert
          v-if="aiDegradedText"
          type="warning"
          show-icon
          :message="aiDegradedText"
          class="split-modal__alert"
        />
        <template v-else-if="aiPlan">
          <div class="split-modal__ai-list">
            <div v-for="group in aiPlan.groups ?? []" :key="group.key" class="split-modal__ai-item">
              <Tag color="purple">{{ group.nodeCount ?? 0 }} 个元件</Tag>
              <span class="split-modal__ai-name">{{ group.name }}</span>
            </div>
          </div>
          <ul v-if="aiResult.explanation?.length" class="split-modal__ai-notes">
            <li v-for="(line, index) in aiResult.explanation" :key="index">{{ line }}</li>
          </ul>
          <span class="split-modal__hint">{{ aiDiffText }}</span>
          <div class="split-modal__ai-actions">
            <Button v-if="!usingAi" size="small" type="primary" ghost @click="adoptAiPlan">
              用这个方案
            </Button>
            <Button v-else size="small" @click="dropAiPlan">换回系统方案</Button>
          </div>
        </template>
        <Alert
          v-if="aiUnmatchedText"
          type="warning"
          show-icon
          :message="aiUnmatchedText"
          class="split-modal__alert"
        />
        <Alert
          v-if="aiCoverageText"
          :type="aiHasGap ? 'warning' : 'success'"
          show-icon
          :message="aiCoverageText"
          class="split-modal__alert"
        />
      </div>

      <Alert
        v-if="degradedText"
        type="warning"
        show-icon
        :message="degradedText"
        class="split-modal__alert"
      />
      <Alert
        v-if="unmatchedText"
        type="warning"
        show-icon
        :message="unmatchedText"
        class="split-modal__alert"
      />
      <Alert
        v-if="droppedText"
        type="warning"
        show-icon
        :message="droppedText"
        class="split-modal__alert"
      />
      <Alert
        v-for="(item, index) in containerWarnings"
        :key="index"
        type="info"
        show-icon
        :message="item.text"
        class="split-modal__alert"
      />

      <template v-if="groups.length">
        <div class="split-modal__summary">
          <Tag v-if="usingAi" color="purple">AI 方案</Tag>
          已勾选 {{ pickedGroups.length }} 张，覆盖 {{ groupedCount }} 个元件（全图
          {{ activePlan?.totalNodes ?? 0 }} 个；接了电源的分区会额外带上同一个电源节点，统计按去重）
          <template v-if="activePlan?.conflicts?.length">
            ·
            {{ activePlan.conflicts.length }} 个元件同时命中多条规则，已按"更长关键词优先"归到一张图
          </template>
        </div>

        <div class="split-modal__list">
          <div v-for="group in groups" :key="group.key" class="split-modal__item">
            <Checkbox
              :checked="group.picked"
              @update:checked="(value: boolean) => toggleGroup(group.key, value)"
            />
            <Input
              v-model:value="nameEdits[group.key]"
              :maxlength="MAX_NAME"
              :placeholder="group.name"
              class="split-modal__name"
            />
            <div class="split-modal__stats">
              <Tag color="blue">{{ group.nodeCount ?? 0 }} 个元件</Tag>
              <Tag>{{ group.edgeCount ?? 0 }} 根线</Tag>
              <Tag v-if="group.crossEdgeCount" color="orange">
                {{ group.crossEdgeCount }} 根线连到其他分区
              </Tag>
              <Tag v-if="group.openEnded" color="red">没追到电源也没追到搭铁</Tag>
              <span class="split-modal__basis">{{ group.basis }}</span>
            </div>
            <div class="split-modal__detail">
              <span v-if="group.seedLabels?.length">命中 {{ group.seedLabels.join('、') }}</span>
              <span v-if="group.throughLabels?.length"
                >· 顺带 {{ group.throughLabels.join('、') }}</span
              >
              <span v-if="group.stopAtLabels?.length"
                >· 追到 {{ group.stopAtLabels.join('、') }}</span
              >
              <span v-if="group.sampleWires?.length"
                >· 线号 {{ group.sampleWires.join('、') }}</span
              >
              <span v-if="group.supplyLabels?.length"
                >· 供电轨 {{ group.supplyLabels.join('、') }}</span
              >
            </div>
          </div>
        </div>
      </template>

      <Alert
        v-if="appliedIds.length"
        type="success"
        show-icon
        :message="`这批拆分已生成 ${appliedIds.length} 张图，返回列表即可查看`"
        class="split-modal__alert"
      />

      <div class="split-modal__footer">
        <Popconfirm
          v-if="appliedIds.length"
          title="撤销会把这批新建的图整批删掉（原图不受影响），确认？"
          ok-text="撤销"
          cancel-text="取消"
          @confirm="undoApply"
        >
          <Button danger :loading="applying">撤销这批拆分</Button>
        </Popconfirm>
        <span class="split-modal__spacer" />
        <Button @click="close">{{ appliedIds.length ? '关闭' : '取消' }}</Button>
        <Button
          v-if="!appliedIds.length"
          type="primary"
          :loading="applying"
          :disabled="!pickedGroups.length"
          @click="confirmApply"
        >
          {{ usingAi ? '按 AI 方案拆成' : '拆成' }} {{ pickedGroups.length || 0 }} 张图
        </Button>
      </div>
    </div>
  </Modal>
</template>

<style scoped>
.split-modal {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.split-modal__lead {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.6));
}

.split-modal__row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.split-modal__switch {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}

.split-modal__hint {
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.45));
}

.split-modal__rules {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.split-modal__rule {
  display: flex;
  align-items: center;
  gap: 8px;
}

.split-modal__alert {
  margin: 0;
}

.split-modal__summary {
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.6));
}

.split-modal__list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 320px;
  overflow-y: auto;
  padding-right: 4px;
}

.split-modal__item {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px 12px;
  border: 1px solid var(--vc-border);
  border-radius: 6px;
  background: var(--vc-bg-card, #fff);
}

.split-modal__item > .ant-checkbox-wrapper,
.split-modal__name {
  align-self: flex-start;
}

.split-modal__item > .ant-checkbox-wrapper {
  position: absolute;
  top: 14px;
  left: 12px;
}

.split-modal__name {
  margin-left: 26px;
  max-width: 320px;
}

.split-modal__stats {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-left: 26px;
}

.split-modal__basis {
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.45));
}

.split-modal__detail {
  margin-left: 26px;
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.55));
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.split-modal__footer {
  display: flex;
  align-items: center;
  gap: 8px;
}

.split-modal__spacer {
  flex: 1 1 auto;
}

/* AI 参考面板（只读） */
.split-modal__ai {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 12px;
  border: 1px dashed var(--vc-border);
  border-radius: 6px;
  background: var(--vc-bg-page, rgba(0, 0, 0, 0.02));
}

.split-modal__ai-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 12px;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.6));
}

.split-modal__ai-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 160px;
  overflow-y: auto;
}

.split-modal__ai-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.split-modal__ai-name {
  font-size: 13px;
}

.split-modal__ai-notes {
  margin: 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--vc-text-secondary, rgba(0, 0, 0, 0.55));
}

.split-modal__ai-actions {
  display: flex;
  gap: 8px;
  padding-top: 4px;
}
</style>
