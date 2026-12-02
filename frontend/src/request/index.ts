/**
 * 全局请求封装
 * - 自动携带 sa-token 登录凭证（header: circuit-token）
 * - 统一处理 HTTP 错误与后端业务状态码
 * - 返回后端 JSON 响应体（BaseResponse 信封），由调用方取 .data
 */
import { TOKEN_NAME, getToken, clearToken } from '@/utils/auth'
import { parseJsonPreservingIds } from '@/utils/json'

/**
 * 后端业务状态码（与后端 ErrorCode 枚举保持一致）
 */
export const ERROR_CODE = {
  /** 成功 */
  SUCCESS: 0,
  /** 请求参数错误 */
  PARAMS_ERROR: 40000,
  /** 未登录 */
  NOT_LOGIN_ERROR: 40100,
  /** 无权限 */
  NO_AUTH_ERROR: 40101,
  /** 禁止访问 */
  FORBIDDEN_ERROR: 40300,
  /** 请求数据不存在 */
  NOT_FOUND_ERROR: 40400,
  /** 系统内部异常 */
  SYSTEM_ERROR: 50000,
  /** 操作失败 */
  OPERATION_ERROR: 50001,
} as const

/** 登录失效（未登录/无权限）：清除本地凭证并回到登录页，登录后自动返回当前页面 */
function redirectToLogin() {
  clearToken()
  const current = window.location.pathname + window.location.search
  if (!window.location.pathname.startsWith(`${import.meta.env.BASE_URL}login`)) {
    window.location.href = `${import.meta.env.BASE_URL}login?redirect=${encodeURIComponent(current)}`
  }
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE' | 'PATCH'
  headers?: Record<string, string>
  /** 请求体（对象会序列化为 JSON） */
  data?: Record<string, any> | any
  /** URL 查询参数 */
  params?: Record<string, any>
  /** 超时时间（毫秒），默认 15000 */
  timeout?: number
  /** 响应类型：默认 json；'blob' 用于文件下载等二进制响应 */
  responseType?: 'json' | 'blob'
  /** 仅在文件下载时校验响应的媒体类型，忽略 charset 等参数 */
  expectedBlobContentType?: string
  /** 默认解析 JSON 字符串字段，原样展示接口文本的调用方可以关闭 */
  parseNestedJson?: boolean
  [key: string]: any
}

/** blob 响应的返回结构：文件体 + 后端 Content-Disposition 提供的文件名（可能缺失） */
export interface BlobDownload {
  blob: Blob
  fileName?: string
}

export class BusinessError extends Error {
  readonly code: number

  constructor(code: number, message: string) {
    super(message)
    this.code = code
  }
}

function parseResponseJson(text: string) {
  try {
    return parseJsonPreservingIds(text)
  } catch {
    return null
  }
}

function throwOnBusinessError(body: unknown, fallback: string) {
  if (body == null || typeof body !== 'object' || !('code' in body)) return

  const code = Number(body.code)
  if (!Number.isFinite(code) || code === ERROR_CODE.SUCCESS) return

  const message = 'message' in body && typeof body.message === 'string' ? body.message : ''
  if (code === ERROR_CODE.NOT_LOGIN_ERROR) {
    redirectToLogin()
    throw new BusinessError(code, message || '登录已失效，请重新登录')
  }
  if (code === ERROR_CODE.NO_AUTH_ERROR) {
    throw new BusinessError(code, message || '无操作权限')
  }
  throw new BusinessError(code, message || fallback)
}

/**
 * 从 Content-Disposition 响应头解析下载文件名：
 * 支持 RFC 5987（filename*=UTF-8''xxx，后端中文文件名的常见形式）与 filename="xxx" 两种写法。
 * 跨域部署时该头需要后端 Access-Control-Expose-Headers 放行，取不到时由调用方自行兜底命名。
 */
function parseContentDispositionFileName(header: string | null): string | undefined {
  if (!header) return undefined
  const utf8Match = header.match(/filename\*\s*=\s*(?:UTF-8|utf-8)''([^;]+)/i)
  if (utf8Match?.[1]) {
    const raw = utf8Match[1].trim().replace(/^"|"$/g, '')
    try {
      return decodeURIComponent(raw)
    } catch {
      return raw
    }
  }
  const plainMatch = header.match(/filename\s*=\s*"?([^";]+)"?/i)
  if (plainMatch?.[1]) {
    try {
      return decodeURIComponent(plainMatch[1].trim())
    } catch {
      return plainMatch[1].trim()
    }
  }
  return undefined
}

/** 接口基础地址：可通过环境变量 VITE_API_BASE_URL 覆盖，默认走 Vite 开发代理 */
export const BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api'

function buildUrl(url: string, params?: Record<string, any>): string {
  const search = new URLSearchParams()
  if (params) {
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null) {
        search.append(key, String(value))
      }
    })
  }
  const query = search.toString()
  return query ? `${url}?${query}` : url
}

/**
 * 递归处理响应数据：将值类型字符串（可能是嵌套 JSON）用 parseJsonPreservingIds 解析
 * 解决后端返回 data 为 JSON 字符串时，内部 Long ID 精度丢失的问题
 */
function deepParseJsonStrings(value: any): any {
  if (typeof value === 'string') {
    const trimmed = value.trim()
    if (
      (trimmed.startsWith('{') && trimmed.endsWith('}')) ||
      (trimmed.startsWith('[') && trimmed.endsWith(']'))
    ) {
      try {
        return parseJsonPreservingIds(trimmed)
      } catch {
        // 不是合法 JSON，保持原样
        return value
      }
    }
    return value
  }
  if (Array.isArray(value)) {
    return value.map((item) => deepParseJsonStrings(item))
  }
  if (value && typeof value === 'object') {
    const result: Record<string, any> = {}
    for (const key of Object.keys(value)) {
      result[key] = deepParseJsonStrings(value[key])
    }
    return result
  }
  return value
}

/**
 * 递归检查待序列化的请求体：发现超出安全整数范围的数值即告警。
 * 响应解析层已将超长 Long 保留为字符串，此处出现超范围 number 说明调用方做了
 * Number()/parseInt() 等不当转换，精度已丢失；生产模式尽量转为字符串兜底。
 */
function assertLongPrecision(value: unknown, path = 'body'): void {
  if (typeof value === 'number' && Number.isInteger(value) && !Number.isSafeInteger(value)) {
    console.error(
      `[Long 精度] 请求参数 ${path}=${value} 超出安全整数范围，精度已丢失，请改用 toLongParam 透传字符串`,
    )
    return
  }
  if (Array.isArray(value)) {
    value.forEach((item, index) => assertLongPrecision(item, `${path}[${index}]`))
    return
  }
  if (value && typeof value === 'object') {
    for (const key of Object.keys(value)) {
      assertLongPrecision((value as Record<string, unknown>)[key], `${path}.${key}`)
    }
  }
}

/** 序列化请求体：超安全整数的数值转为字符串，避免 JSON.stringify 丢失 Long 精度 */
function stringifySafe(value: unknown): string {
  return JSON.stringify(value, (_key, val) =>
    typeof val === 'number' && Number.isInteger(val) && !Number.isSafeInteger(val)
      ? String(val)
      : val,
  )
}

export default async function request<T = any>(
  url: string,
  options: RequestOptions = {},
): Promise<T> {
  const {
    method = 'GET',
    headers = {},
    data,
    params,
    timeout = 15000,
    responseType = 'json',
    expectedBlobContentType,
    parseNestedJson = true,
  } = options

  const token = getToken()
  const requestHeaders: Record<string, string> = { ...headers }
  if (token) {
    requestHeaders[TOKEN_NAME] = token
  }
  const isFormData = typeof FormData !== 'undefined' && data instanceof FormData
  if (data !== undefined && !isFormData && !requestHeaders['Content-Type']) {
    requestHeaders['Content-Type'] = 'application/json'
  }

  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeout)
  try {
    // 发送前校验请求体 Long 精度，尽早暴露不当的 Number() 转换（仅控制台告警，不阻断请求）
    if (data !== undefined && !isFormData) {
      assertLongPrecision(data)
    }
    const response = await fetch(`${BASE_URL}${buildUrl(url, params)}`, {
      method,
      headers: requestHeaders,
      body: data !== undefined ? (isFormData ? data : stringifySafe(data)) : undefined,
      signal: controller.signal,
    })

    // 二进制响应（文件下载）：返回 { blob, fileName }，失败时尝试从响应体提取错误信息
    if (responseType === 'blob') {
      const contentType = response.headers.get('content-type')?.split(';')[0]?.trim().toLowerCase()
      // 后端可能用 HTTP 200 返回 JSON 错误信封
      if (!response.ok || contentType?.includes('json')) {
        const fallback = response.ok ? '下载失败' : `请求失败（HTTP ${response.status}）`
        const body = parseResponseJson(await response.text())
        throwOnBusinessError(body, fallback)
        throw new Error(body?.message || fallback)
      }
      if (expectedBlobContentType && contentType !== expectedBlobContentType) {
        throw new Error('下载失败：服务器未返回预期的文件类型')
      }
      return {
        blob: await response.blob(),
        fileName: parseContentDispositionFileName(response.headers.get('content-disposition')),
      } as T
    }

    // 宽松解析：不依赖 Content-Type，只要文本能解析为 JSON 就按 JSON 处理
    const body = parseResponseJson(await response.text())
    const fallback = response.ok ? '请求失败' : `请求失败（HTTP ${response.status}）`
    throwOnBusinessError(body, fallback)
    if (!response.ok) {
      throw new Error(body?.message || fallback)
    }
    // 递归处理响应中的 JSON 字符串，保留 Long ID 精度
    return (parseNestedJson ? deepParseJsonStrings(body) : body) as T
  } finally {
    clearTimeout(timer)
  }
}
