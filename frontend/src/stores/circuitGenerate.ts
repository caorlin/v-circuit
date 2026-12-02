import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { generateCircuitDiagram } from '@/api/circuitController'
import { openCircuitProgress, subscribeCircuitProgress, type CircuitProgressEvent } from '@/utils/circuit'
import { toLongParam } from '@/utils/json'

/**
 * 电路图 AI 生成任务状态。
 *
 * 任务状态放在 store 而非页面组件内：用户「转为后台运行」后即使离开列表页
 * 再回来，进度依然能续上（utils/circuit.ts 的 SSE 会话缓存 10 分钟事件回放
 * 配合，可恢复完整进度）。
 *
 * 已接入真实接口：
 *  - generateCircuitDiagram(diagramId) → 返回 taskId（字符串 UUID）
 *  - 通过 subscribeCircuitProgress(taskId) 订阅 /circuit/progress/{taskId} 的 SSE 事件
 *    驱动阶段推进与完成/失败状态。
 *
 * 后端推送契约（2026-10-14 核对 CircuitWiresServiceImpl#generateGraph）：
 *  - 中段：连接关系构建完 → send `GENERATE_CIRCUIT_AGENT_RESULT`（唯一一条中间事件）
 *  - 成功：status 置 COMPLETED → send `GENERATE_CIRCUIT_AGENT_COMPLETE` → complete()
 *  - 失败：前置数据校验不通过（线束接线 / 电器清单为空）与落库失败 → `GENERATE_CIRCUIT_AGENT_FAILED`，
 *    其余异常 → `ERROR`，原因一律放在 message 字段；这些分支现在都会 complete() 关流并把状态落 FAILED。
 * 但不假定每条链路都带终止信号（旧版后端有只 complete 不发事件、或 send 后直接抛异常的链路）：
 * 因此本 store 同时订阅 onEvent 与 onEnd：事件先到则已 settle，onEnd 被忽略；
 * 万一事件丢失（旧版后端只 complete 不发事件、或事件被网络吞掉），
 * 「流正常关闭且未收到失败事件」仍可作为成功的兜底判定。
 */

/**
 * 生成阶段 —— 与后端 SSE 事件一一对应（CircuitWiresServiceImpl#generateGraph）：
 *  - 0 校验数据并构建连接关系：接口触发 → 收到 GENERATE_CIRCUIT_AGENT_RESULT
 *  - 1 渲染并生成电路图：RESULT → 收到 GENERATE_CIRCUIT_AGENT_COMPLETE
 *  - 2 生成完成（终态）
 */
export const GEN_STAGES = ['校验数据并构建连接关系', '渲染并生成电路图', '生成完成'] as const

/** 运行中的阶段数（不含末尾的「生成完成」） */
export const GEN_RUNNING_STAGES = GEN_STAGES.length - 1

/**
 * 各运行阶段的预期耗时（秒）。
 * 只用于「阶段内平滑估算进度」——估算值渐近饱和且封顶，
 * 永远不会因为估算而走到 100%，避免没有完成事件时伪造完成。
 */
const STAGE_EXPECT_SECONDS = [45, 180]

/**
 * 事件迟到宽限：某阶段停留超过预期耗时 × 该倍数仍未收到事件时，
 * 才自动推进到下一阶段（兜底网络丢事件，不是伪造进度）。
 * 绝不推进到最后的完成态。
 */
const STAGE_STALL_FACTOR = 2

/**
 * 超时兜底：后端若未推送完成/失败事件（异常链路），避免前端无限转圈。
 * 预期 3-4 分钟，留 2 倍缓冲。
 */
const GENERATE_TIMEOUT_MS = 8 * 60 * 1000

/**
 * onEnd 兜底判定成功的最短已运行秒数。
 * 若连接建立后几秒内就关闭，多半是 taskId 无效 / 请求被立刻拒绝 / 网络闪断，
 * 此时乐观判定成功会误报，故判为失败并保留超时兜底。
 */
const MIN_END_SECONDS = 5

export type GenStatus = 'running' | 'success' | 'error'

export interface GenTask {
  diagramId: string
  diagramName: string
  status: GenStatus
  /** 当前阶段下标：0..GEN_RUNNING_STAGES-1 运行中，GEN_RUNNING_STAGES 为完成 */
  stage: number
  /** 已用秒数 */
  elapsed: number
  /** 进入当前阶段后的秒数（用于阶段内进度估算与迟到判定） */
  stageElapsed: number
  /** 失败原因（status 为 error 时有值） */
  error?: string
  /** 是否已切到后台（面板关闭但任务继续） */
  background: boolean
  /** 后端返回的生成任务 id（SSE 通道键） */
  taskId?: string
}

/** SSE 事件 → 完成信号 */
const COMPLETE_TYPES = new Set(['ALL_COMPLETE', 'GENERATE_CIRCUIT_AGENT_COMPLETE'])
/**
 * SSE 事件 → 阶段推进（**不是**完成信号）。
 * 后端在「连接关系构建完、开始渲染前」推 RESULT，是唯一一条中间事件；
 * 早期版本曾把它当终态，导致生成刚起步就被判完成。
 */
const RESULT_TYPES = new Set(['GENERATE_CIRCUIT_AGENT_RESULT'])
/** SSE 事件 → 失败（前置数据校验/落库失败推 FAILED，其余异常推 ERROR） */
const FAILED_TYPES = new Set(['GENERATE_CIRCUIT_AGENT_FAILED', 'ERROR'])

/**
 * 进度百分比：已完成阶段 + 当前阶段的平滑估算。
 *
 * 阶段内用指数饱和曲线 `1 - e^(-t/τ)`：起步快、越接近预期耗时越慢，
 * 且封顶 0.95 —— 没有真实完成事件时进度条永远不会走到 100%，
 * 避免「估算把进度推满、结果还在跑」的假象。
 */
export function computeTaskProgress(task: GenTask): number {
  if (task.status === 'success' || task.stage >= GEN_RUNNING_STAGES) return 100
  const expect = STAGE_EXPECT_SECONDS[task.stage] ?? 120
  const inStage = Math.min(1 - Math.exp(-task.stageElapsed / (expect / 1.5)), 0.95)
  return Math.round(((task.stage + inStage) / GEN_RUNNING_STAGES) * 100)
}

export const useCircuitGenerateStore = defineStore('circuitGenerate', () => {
  /** 以电路图 id 为键的任务表 */
  const tasks = ref<Record<string, GenTask>>({})
  /** 每个任务的计时器句柄（elapsed + 软阶段推进），独立于 tasks 以便取消/结束时清理 */
  const timers = new Map<string, ReturnType<typeof setInterval>>()
  /** 每个任务的 SSE 订阅句柄，便于取消时 unsubscribe */
  const subs = new Map<string, { close: () => void }>()
  /** 每个任务的超时兜底句柄 */
  const timeouts = new Map<string, ReturnType<typeof setTimeout>>()

  const runningCount = computed(
    () => Object.values(tasks.value).filter((task) => task.status === 'running').length,
  )

  function clearTimer(id: string) {
    const timer = timers.get(id)
    if (timer !== undefined) {
      clearInterval(timer)
      timers.delete(id)
    }
  }

  function clearTimeoutHandle(id: string) {
    const t = timeouts.get(id)
    if (t !== undefined) {
      clearTimeout(t)
      timeouts.delete(id)
    }
  }

  function unsubscribe(id: string) {
    const sub = subs.get(id)
    if (sub) {
      sub.close()
      subs.delete(id)
    }
  }

  /** 彻底清理某任务的所有句柄与订阅 */
  function cleanup(id: string) {
    clearTimer(id)
    clearTimeoutHandle(id)
    unsubscribe(id)
  }

  function getTask(id: string | number | null | undefined): GenTask | undefined {
    if (id == null) return undefined
    return tasks.value[String(id)]
  }

  function extractError(e: CircuitProgressEvent): string {
    if (typeof e.error === 'string') return e.error
    if (e.error && typeof e.error === 'object') {
      const msg = (e.error as Record<string, unknown>).message
      return typeof msg === 'string' ? msg : JSON.stringify(e.error)
    }
    if (e.desc) return e.desc
    // 后端 sendSseMessage 固定把原因放在 message 字段（{"type":"ERROR","message":"..."}）
    if (typeof e.message === 'string' && e.message.trim()) return e.message
    return '生成失败，请查看后端日志'
  }

  /** 标记任务成功 */
  function succeed(id: string) {
    const task = tasks.value[id]
    if (!task) return
    cleanup(id)
    task.status = 'success'
    task.stage = GEN_RUNNING_STAGES
  }

  /** 标记任务失败 */
  function fail(id: string, reason: string) {
    const task = tasks.value[id]
    if (!task) return
    cleanup(id)
    task.status = 'error'
    task.error = reason
  }

  /** 软超时兜底：仍未完成时标记失败 */
  function failTimeout(id: string) {
    const task = tasks.value[id]
    if (!task || task.status !== 'running') return
    fail(id, '生成超时（超过 8 分钟仍未收到完成信号），请检查后端日志或重试')
  }

  /**
   * 推进阶段（只前进不回退，且永远不推到完成态）。
   * @param target 指定目标阶段（事件驱动）；缺省为「前进一格」（超时兜底）
   */
  function advanceStage(id: string, target?: number) {
    const task = tasks.value[id]
    if (!task || task.status !== 'running') return
    const next = Math.min(target ?? task.stage + 1, GEN_RUNNING_STAGES - 1)
    if (next <= task.stage) return
    task.stage = next
    task.stageElapsed = 0
  }

  /** SSE 事件处理：推进阶段 / 完成 / 失败 */
  function handleEvent(id: string, e: CircuitProgressEvent) {
    const task = tasks.value[id]
    if (!task || task.status !== 'running') return
    const type = e.type
    if (COMPLETE_TYPES.has(type)) {
      succeed(id)
    } else if (RESULT_TYPES.has(type)) {
      // 后端在「连接关系构建完成、开始渲染前」推 RESULT：只是阶段推进，不是结束
      advanceStage(id, 1)
    } else if (FAILED_TYPES.has(type)) {
      fail(id, extractError(e))
    }
  }

  /**
   * SSE 流结束（后端 emitter.complete()）。
   *
   * 成功路径的事件可能因网络/旧版本丢失，所以「流正常关闭且未收到失败事件」
   * 仍作为完成信号的兜底；失败路径会先推 ERROR/FAILED 使任务已 settle，此处忽略。
   */
  function handleEnd(id: string) {
    const task = tasks.value[id]
    // 已结束/已取消的任务不重复判定
    if (!task || task.status !== 'running') return
    if (task.elapsed < MIN_END_SECONDS) {
      fail(id, '生成任务连接已关闭但未返回结果，请检查后端日志或重试')
      return
    }
    succeed(id)
  }

  /** 触发生成：调用后端 + 订阅 SSE。返回本次触发的结果，便于调用方在 UI 上反馈。 */
  async function start(payload: {
    diagramId: string
    diagramName: string
  }): Promise<{ ok: boolean; error?: string }> {
    const id = payload.diagramId
    cleanup(id)
    tasks.value[id] = {
      diagramId: id,
      diagramName: payload.diagramName,
      status: 'running',
      stage: 0,
      elapsed: 0,
      stageElapsed: 0,
      background: false,
    }

    // 计时 + 阶段迟到兜底：阶段推进默认由 SSE 事件驱动，
    // 仅当某阶段停留超过「预期耗时 × 2」仍无事件时才自动前进一格（不推到完成态）。
    const timer = setInterval(() => {
      const task = tasks.value[id]
      if (!task || task.status !== 'running') {
        clearTimer(id)
        return
      }
      task.elapsed += 1
      task.stageElapsed += 1
      const expect = STAGE_EXPECT_SECONDS[task.stage] ?? 120
      if (task.stage < GEN_RUNNING_STAGES - 1 && task.stageElapsed > expect * STAGE_STALL_FACTOR) {
        advanceStage(id)
      }
    }, 1000)
    timers.set(id, timer)

    try {
      // diagramId 为 Long，按字符串透传（toLongParam 返回字符串，as number 仅为满足生成类型）
      const res = await generateCircuitDiagram({ diagramId: toLongParam(id) as number })
      const taskId = res.data as string | undefined
      // 任务可能已被取消
      const task = tasks.value[id]
      if (!task || task.status !== 'running') {
        cleanup(id)
        return { ok: true }
      }
      if (!taskId) {
        fail(id, '后端未返回生成任务 id')
        return { ok: false, error: '后端未返回生成任务 id' }
      }
      task.taskId = taskId

      // 先建立 SSE 连接，避免丢失早期事件；再订阅回放/监听
      openCircuitProgress(taskId)
      const sub = subscribeCircuitProgress(taskId, {
        onEvent: (e) => handleEvent(id, e),
        onEnd: () => handleEnd(id),
        onError: () => {
          // SSE 连接层错误：保留超时兜底，不立即判定失败
        },
      })
      subs.set(id, sub)

      // 超时兜底
      timeouts.set(
        id,
        setTimeout(() => failTimeout(id), GENERATE_TIMEOUT_MS),
      )
      return { ok: true }
    } catch (err) {
      const reason = err instanceof Error ? err.message : '触发生成失败'
      const task = tasks.value[id]
      if (task && task.status === 'running') {
        fail(id, reason)
      }
      // 触发阶段即失败（后端直接拒绝，如「电路图正在创建中」）：
      // 没有真实任务在跑，直接清理掉占位任务，避免列表显示虚假的"生成中"
      cleanup(id)
      delete tasks.value[id]
      return { ok: false, error: reason }
    }
  }

  /** 转为后台运行：仅关闭面板，任务继续 */
  function toBackground(id: string) {
    const task = tasks.value[id]
    if (task) task.background = true
  }

  /** 重新打开面板（从后台切回前台） */
  function openPanel(id: string) {
    const task = tasks.value[id]
    if (task) task.background = false
  }

  /** 取消生成：停止并丢弃任务（注：当前后端未提供取消端点，仅清理本地状态） */
  function cancel(id: string) {
    cleanup(id)
    delete tasks.value[id]
  }

  /** 关闭并清理（用于完成/失败后关闭面板） */
  function clear(id: string) {
    cleanup(id)
    delete tasks.value[id]
  }

  /** 重试：重新走一遍生成流程 */
  function retry(id: string) {
    const task = tasks.value[id]
    if (!task) return
    start({ diagramId: id, diagramName: task.diagramName })
  }

  return {
    tasks,
    runningCount,
    getTask,
    start,
    toBackground,
    openPanel,
    cancel,
    clear,
    retry,
  }
})
