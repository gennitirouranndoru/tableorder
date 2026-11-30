import http from './http'

// 顧客側の QR コードの読み取り先と利用開始の API（API 詳細仕様 4.1、4.2）。どちらも認証不要

// data は { tableName, displayStatus }。無効なトークンは INVALID_TABLE_TOKEN になる（4.1）
export function fetchTable(tableToken) {
  return http.get(`/customer/tables/${encodeURIComponent(tableToken)}`)
}

// 空席なら guestCount で利用を開始し（result: START）、利用中・会計待ちなら参加する（result: JOIN）。
// 参加では guestCount を送らなくてよい。data は顧客向けセッション（2.1）と result（4.2）
export function startOrJoinSession(tableToken, guestCount = null) {
  return http.post(`/customer/tables/${encodeURIComponent(tableToken)}/session`, { guestCount })
}

// 現在の利用セッション（4.3）。data は顧客向けセッション（2.1）。
// 会計済み・強制クローズ済みなら SESSION_CLOSED、トークンが無い・存在しなければ UNAUTHORIZED になる
export function fetchCurrentSession(sessionToken) {
  return http.get('/customer/session', {
    headers: sessionToken ? { 'X-Session-Token': sessionToken } : {},
  })
}
