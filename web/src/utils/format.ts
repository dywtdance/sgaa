// 显示用的格式化。后端时间为北京时间的 LocalDateTime，形如 2026-12-13T15:30:00，不带时区。

/** 今天显示“15:30”，今年显示“12-13 15:30”，更早显示“2025-12-13” */
export function formatShortTime(value: string | null | undefined, now: Date = new Date()): string {
  if (!value) return ''
  const date = value.slice(0, 10)
  const time = value.slice(11, 16)
  const today = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
  if (date === today) return time
  if (date.slice(0, 4) === String(now.getFullYear())) return `${date.slice(5)} ${time}`
  return date
}

function pad(n: number): string {
  return String(n).padStart(2, '0')
}
