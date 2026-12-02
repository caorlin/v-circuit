/**
 * JSON 解析工具
 * 后端使用雪花 ID（超过 JS 安全整数范围），普通 JSON.parse 会丢失精度，
 * 这里在解析前把超出安全范围的整数字面量加上引号，作为字符串保留精确值。
 */

/**
 * 把 JSON 文本中（字符串外）超过 16 位的**整数**加引号，避免精度丢失。
 *
 * <p>必须按「完整数字 token」判断，而不是见到数字就往后数位数：
 * `0.5196493612753379` 的小数部分也是 16 位数字，若按后者处理会切出
 * `0."5196493612753379"` 这种非法 JSON（报错 Unterminated fractional number）。
 * 因此这里先按 JSON 数字文法扫完整 token（`-?int(.frac)?([eE][+-]?digits)?`），
 * 只有「没有小数点、没有指数」的纯整数且位数 ≥ 16 才加引号。
 */
function quoteUnsafeIntegers(text: string): string {
  let result = ''
  let inString = false
  let i = 0
  while (i < text.length) {
    const ch = text.charAt(i)
    if (inString) {
      result += ch
      if (ch === '\\') {
        result += text.charAt(i + 1)
        i += 2
        continue
      }
      if (ch === '"') {
        inString = false
      }
      i++
      continue
    }
    if (ch === '"') {
      inString = true
      result += ch
      i++
      continue
    }
    // 数字 token 的起始：'-' 或「前面不是数字/小数点/指数符号」的数字
    const prev = i > 0 ? text.charAt(i - 1) : ''
    const isDigit = ch >= '0' && ch <= '9'
    const isNumberStart =
      ch === '-' || (isDigit && !(prev >= '0' && prev <= '9') && !'.eE+-'.includes(prev))
    if (isNumberStart) {
      let j = i
      if (text.charAt(j) === '-') {
        j++
      }
      const start = j
      while (j < text.length && text.charAt(j) >= '0' && text.charAt(j) <= '9') {
        j++
      }
      // 小数部分 / 指数部分：存在其一就不是整数，整段保持原样
      let isInteger = true
      if (text.charAt(j) === '.') {
        isInteger = false
        j++
        while (j < text.length && text.charAt(j) >= '0' && text.charAt(j) <= '9') {
          j++
        }
      }
      if (text.charAt(j) === 'e' || text.charAt(j) === 'E') {
        isInteger = false
        j++
        if (text.charAt(j) === '+' || text.charAt(j) === '-') {
          j++
        }
        while (j < text.length && text.charAt(j) >= '0' && text.charAt(j) <= '9') {
          j++
        }
      }
      if (isInteger && j - start >= 16) {
        result += `"${text.slice(i, j)}"`
      } else {
        result += text.slice(i, j)
      }
      i = j
      continue
    }
    result += ch
    i++
  }
  return result
}

/** 解析 JSON 并保留超长整数（如雪花 ID）为字符串 */
export function parseJsonPreservingIds(text: string): any {
  return JSON.parse(quoteUnsafeIntegers(text))
}

/**
 * Long 型 ID 在前端的统一类型：请求层解析后可能是 number（安全范围内）或 string（超安全范围）。
 * 禁止对 Long ID 做 Number()/parseInt() 转换，回传后端时一律使用 toLongParam 透传。
 */
export type LongId = number | string

/**
 * 将 Long 参数安全地转为接口入参，绝不丢失精度：
 * - 字符串：校验为纯整数后原样透传（保留完整精度）
 * - 数字：安全范围内原样使用；超出范围说明精度已不可恢复，转为字符串并告警（开发模式直接抛错，尽早暴露）
 */
export function toLongParam(value: unknown): LongId | undefined {
  if (value === undefined || value === null || value === '') {
    return undefined
  }
  if (typeof value === 'string') {
    const trimmed = value.trim()
    return /^-?\d+$/.test(trimmed) ? trimmed : undefined
  }
  if (typeof value === 'number') {
    if (Number.isSafeInteger(value)) {
      return value
    }
    const text = String(value)
    console.error(`[Long 精度] 数值超出安全整数范围，精度已丢失且不可恢复：${text}`)
    if (import.meta.env.DEV) {
      throw new Error(
        `Long 精度丢失：${text}，请使用 toLongParam 透传字符串型 ID，禁止 Number() 转换`,
      )
    }
    return text
  }
  return undefined
}
