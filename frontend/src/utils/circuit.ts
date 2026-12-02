/**
 * 电路图相关接口封装
 * - subscribeCircuitProgress：订阅电路图生成进度（SSE）
 * 注意：放在 src/utils 下，避免被 openapi2ts 重新生成时清空 src/api 目录。
 */
import request, { BASE_URL, type BlobDownload } from '@/request'
import { TOKEN_NAME, getToken } from '@/utils/auth'
import { parseJsonPreservingIds } from '@/utils/json'

/** 压缩包文件类型（与后端 FileTypeEnum.ARCHIVE 的 type 值保持一致） */
export const ARCHIVE_FILE_TYPE = 'archive'

export function downloadCircuitWireTemplate(): Promise<BlobDownload> {
  return request<BlobDownload>('/circuit/wires/template', {
    method: 'GET',
    responseType: 'blob',
    expectedBlobContentType: 'application/octet-stream',
    timeout: 60_000,
  })
}

export function downloadCircuitDockingTemplate(): Promise<BlobDownload> {
  return request<BlobDownload>('/circuit/docking/plugin/template', {
    method: 'GET',
    responseType: 'blob',
    expectedBlobContentType: 'application/octet-stream',
    timeout: 60_000,
  })
}

/** SSE 进度事件类型（与后端枚举保持一致） */
export type CircuitProgressType =
  | 'DECOMPRESS_AGENT_COMPLETE'
  | 'EXTRACT_TABLE_AGENT_COMPLETE'
  | 'EXTRACT_TABLE_AGENT_SUCCEED_RESULT'
  | 'EXTRACT_TABLE_AGENT_FAILED_RESULT'
  | 'GENERATE_CIRCUIT_AGENT_RESULT'
  | 'GENERATE_CIRCUIT_AGENT_COMPLETE'
  | 'GENERATE_CIRCUIT_AGENT_FAILED'
  | 'CREATE_TOPOLOGY_GRAPH_AGENT_RESULT'
  | 'ALL_COMPLETE'
  | 'ERROR'

export interface CircuitProgressEvent {
  type: CircuitProgressType
  desc?: string
  /** 文件类型：pdf / archive，用于区分 result 是文件 id 还是文件元数据 id */
  fileType?: string
  /** 电路图生成完成事件携带的文件元数据 id */
  fileMetadataId?: number | string
  /** ERROR 事件携带的错误信息（后端 Map 格式） */
  error?: string | Record<string, any>
  [key: string]: any
}

export interface CircuitProgressHandlers {
  onEvent: (event: CircuitProgressEvent) => void
  onError?: (error: Error) => void
  onEnd?: () => void
}

function parseDataLine(data: string): CircuitProgressEvent {
  try {
    return parseJsonPreservingIds(data) as CircuitProgressEvent
  } catch {
    return { type: data as CircuitProgressType }
  }
}

/** 已终止的任务会话保留时长：期间返回页面仍可回放完整事件，之后释放内存 */
const SESSION_RETAIN_MS = 10 * 60 * 1000

interface CircuitProgressSession {
  close: () => void
  subscribers: Set<CircuitProgressHandlers>
  buffered: CircuitProgressEvent[]
  ended: boolean
  error?: Error
}

/** 同一任务的所有订阅会话，保证创建后提前建立的连接被生成页复用 */
const progressSessions = new Map<string, CircuitProgressSession>()

/** 建立原始 SSE 流连接，事件统一分发并缓存到 session */
function connectCircuitProgressStream(taskId: string, session: CircuitProgressSession) {
  const controller = new AbortController()
  const token = getToken()
  const headers: Record<string, string> = {}
  if (token) {
    headers[TOKEN_NAME] = token
  }

  ;(async () => {
    try {
      const response = await fetch(`${BASE_URL}/circuit/progress/${encodeURIComponent(taskId)}`, {
        headers,
        signal: controller.signal,
      })
      if (!response.ok || !response.body) {
        throw new Error(`SSE 连接失败（HTTP ${response.status}）`)
      }

      const reader = response.body.getReader()
      const decoder = new TextDecoder('utf-8')
      let buffer = ''
      for (;;) {
        const { done, value } = await reader.read()
        if (done) {
          break
        }
        buffer += decoder.decode(value, { stream: true })
        const parts = buffer.split(/\r?\n\r?\n/)
        buffer = parts.pop() ?? ''
        for (const part of parts) {
          let data = ''
          for (const line of part.split(/\r?\n/)) {
            if (line.startsWith('data:')) {
              data += (data ? '\n' : '') + line.slice(5).trimStart()
            }
          }
          if (data) {
            const event = parseDataLine(data)
            session.buffered.push(event)
            for (const handler of session.subscribers) {
              handler.onEvent?.(event)
            }
          }
        }
      }
      session.ended = true
      // 流正常结束，延迟释放会话缓存，期间返回页面仍可回放完整事件历史
      setTimeout(() => progressSessions.delete(taskId), SESSION_RETAIN_MS)
      for (const handler of session.subscribers) {
        handler.onEnd?.()
      }
    } catch (error) {
      const normalized = error instanceof Error ? error : new Error(String(error))
      if (!controller.signal.aborted) {
        session.error = normalized
        setTimeout(() => progressSessions.delete(taskId), SESSION_RETAIN_MS)
        for (const handler of session.subscribers) {
          handler.onError?.(normalized)
        }
      }
    }
  })()

  return () => controller.abort()
}

function createProgressSession(taskId: string): CircuitProgressSession {
  const session: CircuitProgressSession = {
    close: () => {},
    subscribers: new Set(),
    buffered: [],
    ended: false,
  }
  const closeStream = connectCircuitProgressStream(taskId, session)
  session.close = () => {
    closeStream()
    progressSessions.delete(taskId)
  }
  progressSessions.set(taskId, session)
  return session
}

/**
 * 创建成功后立即建立 SSE 连接
 * 事件会缓存在会话中，生成页订阅后统一回放，避免创建到跳转期间丢失事件
 */
export function openCircuitProgress(taskId: string) {
  if (!taskId || progressSessions.has(taskId)) {
    return
  }
  createProgressSession(taskId)
}

/**
 * 订阅电路图生成进度（SSE）
 * 同一任务复用同一个连接；新订阅者会回放已缓存的事件。
 * 取消订阅仅移除事件监听，不会断开底层 SSE 连接：
 * 电路图生成耗时较长，用户中途离开页面时保持连接可让任务顺利跑完，
 * 返回页面重新订阅即可回放全部历史事件（主动断开会导致后端推送报错）。
 * @param taskId createCircuit 返回的任务 id
 * @returns close 方法用于取消订阅（不断开连接，流自然结束后会话自动释放）
 */
export function subscribeCircuitProgress(taskId: string, handlers: CircuitProgressHandlers) {
  const session = progressSessions.get(taskId) ?? createProgressSession(taskId)

  // 回放已缓存事件，保证新订阅者拿到完整状态
  for (const event of session.buffered) {
    handlers.onEvent?.(event)
  }
  session.subscribers.add(handlers)
  if (session.error) {
    handlers.onError?.(session.error)
  } else if (session.ended) {
    handlers.onEnd?.()
  }

  return {
    close: () => {
      session.subscribers.delete(handlers)
    },
  }
}
