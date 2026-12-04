const formatter = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
})

export function parseTimeMillis(value?: string | null): number | null {
  if (!value) return null
  const input = value.trim().replace(' ', 'T')
  const localTime = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?$/.test(input)
  const timestamp = Date.parse(localTime ? `${input}+08:00` : input)
  return Number.isFinite(timestamp) ? timestamp : null
}

export function formatDateTime(value?: string | null): string {
  const timestamp = parseTimeMillis(value)
  return timestamp === null ? '--' : formatter.format(timestamp)
}
