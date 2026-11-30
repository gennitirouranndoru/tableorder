import { useRouter } from 'vue-router'
import { ApiError } from '../api/http'

// 利用終了・無効な QR コードのエラーを受け取ったら、利用終了・エラー画面（SC-C-07）へ移動する。
// SESSION_CLOSED は「ご利用ありがとうございました」（US-09）、
// INVALID_TABLE_TOKEN は「この QR コードは無効です」（US-01 受け入れ条件 3）を表示する。
// それ以外のエラー（QR コード未読み取り、通信失敗など）は呼び出し元の画面で表示する
export function useClosedRedirect(tableToken) {
  const router = useRouter()

  // 移動したら true を返す。呼び出し元は true のとき、エラーの表示を省略する
  function redirectIfClosed(error) {
    if (!(error instanceof ApiError)) {
      return false
    }
    if (error.code === 'SESSION_CLOSED') {
      router.replace({ name: 'customer-closed', params: { tableToken } })
      return true
    }
    if (error.code === 'INVALID_TABLE_TOKEN') {
      router.replace({ name: 'customer-closed', params: { tableToken }, query: { reason: 'invalid' } })
      return true
    }
    return false
  }

  return { redirectIfClosed }
}
