import http from './http'

// 顧客側の呼び出し API（API 詳細仕様 4.11）。セッショントークンをヘッダー X-Session-Token に付ける

// 呼び出し種別（用語集 6）と画面に表示する名前。表示はこの順に並べる
export const STAFF_CALL_TYPES = [
  { callType: 'STAFF', label: '店員呼び出し' },
  { callType: 'WATER', label: 'お水' },
  { callType: 'CHECKOUT', label: 'お会計' },
]

function sessionHeaders(sessionToken) {
  return sessionToken ? { 'X-Session-Token': sessionToken } : {}
}

// 店員を呼び出す。data は { callId, callType, calledAt }（2.7 の顧客向け）。
// 30 秒以内に同じ種別を呼び出していれば CALL_TOO_FREQUENT（US-08 受け入れ条件 3）
export function createStaffCall(sessionToken, callType) {
  return http.post('/customer/calls', { callType }, { headers: sessionHeaders(sessionToken) })
}
