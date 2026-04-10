/**
 * 相对时间格式化工具
 * - 今天：HH:mm（例 14:30）
 * - 今年非今天：MM-DD HH:mm（例 06-15 14:30）
 * - 去年及更早：YYYY-MM-DD HH:mm（例 2024-06-15 14:30）
 */
export function formatRelativeTime(isoString: string | undefined | null): string {
  if (!isoString) return ''
  const d = new Date(isoString)
  if (Number.isNaN(d.getTime())) return ''
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')

  const isToday = d.toDateString() === now.toDateString()
  const isThisYear = d.getFullYear() === now.getFullYear()

  if (isToday) {
    return `${pad(d.getHours())}:${pad(d.getMinutes())}`
  }
  if (isThisYear) {
    return `${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
  }
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/**
 * 格式化运行耗时
 * - < 1s：四舍五入到 ms
 * - >= 1s：保留 2 位小数 s
 */
export function formatDuration(ms?: number | null): string {
  if (ms == null) return '—'
  if (ms < 1000) return `${Math.round(ms)} ms`
  return `${(ms / 1000).toFixed(2)} s`
}
