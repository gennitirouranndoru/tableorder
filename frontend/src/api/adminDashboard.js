import http from './http'

// ダッシュボードの API（API 詳細仕様 5.5）

// data は { tables, recentCalls }
export function fetchDashboard() {
  return http.get('/admin/dashboard')
}
