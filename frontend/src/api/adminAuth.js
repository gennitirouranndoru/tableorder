import http from './http'

// 店舗側の認証 API（API 詳細仕様 5.1〜5.4）

export function login(password) {
  return http.post('/admin/auth/login', { password })
}

export function logout() {
  return http.post('/admin/auth/logout')
}

// 未ログインでも CSRF Cookie を受け取るために呼んでよい（未ログインなら UNAUTHORIZED）
export function fetchMe() {
  return http.get('/admin/auth/me')
}

// 確認用の再入力は画面で照合し、API には送らない
export function changePassword(currentPassword, newPassword) {
  return http.put('/admin/auth/password', { currentPassword, newPassword })
}
