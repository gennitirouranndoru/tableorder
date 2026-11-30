// セッショントークンをテーブルトークンごとに localStorage に保存する（技術設計書 8.2）。
// 以降の顧客 API は、このトークンを X-Session-Token ヘッダーに付けて呼び出す

const KEY_PREFIX = 'tableorder.sessionToken.'

export function saveSessionToken(tableToken, sessionToken) {
  localStorage.setItem(KEY_PREFIX + tableToken, sessionToken)
}

export function loadSessionToken(tableToken) {
  return localStorage.getItem(KEY_PREFIX + tableToken)
}
