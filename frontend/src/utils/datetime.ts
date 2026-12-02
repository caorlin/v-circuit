/**
 * 时间展示格式化
 * 后端 LocalDateTime 以 ISO 串返回（如 2026-10-10T09:45:02），直接展示会带「T」。
 * 这里做纯字符串规整（不走 new Date() 解析，避免时区偏移与解析差异），
 * 统一转为「YYYY-MM-DD HH:mm:ss」展示。
 */

/**
 * 格式化后端时间串：
 * - 空（null/undefined/空串）返回「—」
 * - `2026-10-10T09:45:02` → `2026-10-10 09:45:02`
 * - `2026-10-10T09:45` → `2026-10-10 09:45:00`（秒缺省补 00）
 * - 带毫秒/时区（`2026-10-10T09:45:02.123+08:00`）只保留到秒
 * - 其它无法识别的格式原样返回
 */
export function formatDateTime(text?: string | null): string {
  if (text == null) return '—'
  const s = String(text).trim()
  if (!s) return '—'
  const m = s.match(/^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})(?::(\d{2}))?(?:\.\d+)?(?:Z|[+-]\d{2}:?\d{2})?$/)
  if (m) return `${m[1]} ${m[2]}:${m[3] ?? '00'}`
  return s
}
