import axios from 'axios'

// API 呼び出しで失敗したときに投げるエラー。画面は code と message で表示を分ける
export class ApiError extends Error {
  constructor({ status, code, message, data }) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.data = data
  }
}

export const NETWORK_ERROR_CODE = 'NETWORK_ERROR'
const NETWORK_ERROR_MESSAGE = '通信に失敗しました。時間をおいて再度お試しください。'

// 同一オリジンで動かすため、CSRF トークンは axios が Cookie（XSRF-TOKEN）から
// ヘッダー（X-XSRF-TOKEN）へ自動で付ける（技術設計書 8.1）
const http = axios.create({
  baseURL: '/api',
  headers: { 'Content-Type': 'application/json' },
})

// 成功時は共通レスポンスの data だけを返し、失敗時は ApiError にそろえる
http.interceptors.response.use(
  (response) => response.data.data,
  (error) => {
    const body = error.response?.data
    if (body && typeof body.code === 'string') {
      return Promise.reject(
        new ApiError({
          status: error.response.status,
          code: body.code,
          message: body.message,
          data: body.data ?? null,
        }),
      )
    }
    // サーバーに届かなかった、または共通形式ではない応答（プロキシのエラーなど）は通信エラーにする
    return Promise.reject(
      new ApiError({
        status: error.response?.status ?? 0,
        code: NETWORK_ERROR_CODE,
        message: NETWORK_ERROR_MESSAGE,
        data: null,
      }),
    )
  },
)

export default http
