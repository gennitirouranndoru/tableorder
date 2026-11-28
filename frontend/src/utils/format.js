// 画面表示用の共通関数。日時は Asia/Tokyo で表示する

const timeFormatter = new Intl.DateTimeFormat('ja-JP', {
  timeZone: 'Asia/Tokyo',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

const fileDateTimeFormatter = new Intl.DateTimeFormat('ja-JP', {
  timeZone: 'Asia/Tokyo',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

// 金額（税込の整数）を「1,280円」の形にする
export function formatYen(amount) {
  return `${amount.toLocaleString('ja-JP')}円`
}

// ISO 8601 の日時文字列を「20:05」の形にする
export function formatTime(dateTimeText) {
  return timeFormatter.format(new Date(dateTimeText))
}

// ISO 8601 の日時文字列をファイル名用の「20261128-2007」の形にする
export function formatFileDateTime(dateTimeText) {
  const parts = Object.fromEntries(
    fileDateTimeFormatter
      .formatToParts(new Date(dateTimeText))
      .map((part) => [part.type, part.value]),
  )
  return `${parts.year}${parts.month}${parts.day}-${parts.hour}${parts.minute}`
}

// 開始時刻から現在までの経過時間を「38分」「1時間12分」の形にする
export function formatElapsed(startedAtText, nowMillis) {
  const elapsedMillis = Math.max(0, nowMillis - new Date(startedAtText).getTime())
  const totalMinutes = Math.floor(elapsedMillis / 60000)
  const hours = Math.floor(totalMinutes / 60)
  const minutes = totalMinutes % 60
  return hours > 0 ? `${hours}時間${minutes}分` : `${minutes}分`
}
