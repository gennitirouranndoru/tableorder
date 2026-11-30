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

const monthDayTimeFormatter = new Intl.DateTimeFormat('ja-JP', {
  timeZone: 'Asia/Tokyo',
  month: 'numeric',
  day: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

const dateFormatter = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Tokyo',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

// Asia/Tokyo の今日を「2026-11-29」の形で返す
export function todayDateText() {
  return dateFormatter.format(new Date())
}

// 「2026-11-29」の形の日付に days 日を足す（負の数で過去）
export function addDaysToDateText(dateText, days) {
  const date = new Date(`${dateText}T00:00:00Z`)
  date.setUTCDate(date.getUTCDate() + days)
  return date.toISOString().slice(0, 10)
}

// 「2026-11-29」の形の日付の曜日を返す。0 が日曜、1 が月曜
export function weekdayOfDateText(dateText) {
  return new Date(`${dateText}T00:00:00Z`).getUTCDay()
}

// 「2026-11-29」の形の日付を「11/29（日）」の形にする
export function formatDateWithWeekday(dateText) {
  const date = new Date(`${dateText}T00:00:00Z`)
  const weekday = '日月火水木金土'[date.getUTCDay()]
  return `${date.getUTCMonth() + 1}/${date.getUTCDate()}（${weekday}）`
}

// 金額（税込の整数）を「1,280円」の形にする
export function formatYen(amount) {
  return `${amount.toLocaleString('ja-JP')}円`
}

// ISO 8601 の日時文字列を「20:05」の形にする
export function formatTime(dateTimeText) {
  return timeFormatter.format(new Date(dateTimeText))
}

// ISO 8601 の日時文字列を「11/28 20:07」の形にする
export function formatMonthDayTime(dateTimeText) {
  return monthDayTimeFormatter.format(new Date(dateTimeText))
}

// ISO 8601 の日時文字列を「2026/11/28 20:07」の形にする
export function formatDateTime(dateTimeText) {
  const parts = Object.fromEntries(
    fileDateTimeFormatter
      .formatToParts(new Date(dateTimeText))
      .map((part) => [part.type, part.value]),
  )
  return `${parts.year}/${parts.month}/${parts.day} ${parts.hour}:${parts.minute}`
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
