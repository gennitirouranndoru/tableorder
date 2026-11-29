import http from './http'

// テーブル管理の API（API 詳細仕様 5.24〜5.28）

// data は { tables: [テーブル（2.9）] }。テーブル名の順に並ぶ（5.24）
export function fetchTables() {
  return http.get('/admin/tables')
}

// data は追加したテーブル。テーブルトークンはサーバーが発行する（5.25）
export function addTable(name) {
  return http.post('/admin/tables', { name })
}

// data は更新したテーブル。テーブルトークンは変わらない（5.26）
export function updateTable(tableId, name) {
  return http.put(`/admin/tables/${tableId}`, { name })
}

// 利用中・会計待ちのテーブルは TABLE_IN_USE になる（5.27）
export function deleteTable(tableId) {
  return http.delete(`/admin/tables/${tableId}`)
}

// data は { tableId, tableName, tableToken, entryPath }。古い QR コードは無効になる（5.28）
export function regenerateTableToken(tableId) {
  return http.post(`/admin/tables/${tableId}/regenerate-token`)
}
