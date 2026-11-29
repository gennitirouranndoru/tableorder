import http from './http'

// 利用セッションの API（API 詳細仕様 5.8〜5.11）

// data は利用セッションの明細（5.8）。終了済みのセッションも取得できる
export function fetchSessionDetail(sessionId) {
  return http.get(`/admin/sessions/${sessionId}`)
}

// 会計済みにする（5.9）。data は { sessionId, status, closedAt }
export function checkoutSession(sessionId) {
  return http.post(`/admin/sessions/${sessionId}/checkout`)
}

// 会計せずに強制クローズする（5.10）。data は 5.9 と同じ
export function forceCloseSession(sessionId) {
  return http.post(`/admin/sessions/${sessionId}/force-close`)
}

// テーブルで最後に終了した利用セッションを再開する（5.11）。data は再開したセッション
export function reopenLastSession(tableId) {
  return http.post(`/admin/tables/${tableId}/reopen-last-session`)
}
