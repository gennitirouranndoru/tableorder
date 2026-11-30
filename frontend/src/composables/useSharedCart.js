import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ApiError } from '../api/http'
import { fetchCart } from '../api/customerCart'
import { subscribeSessionTopic } from '../realtime/sessionTopic'
import { loadSessionToken } from '../utils/sessionToken'
import { useClosedRedirect } from './useClosedRedirect'

// 同じ利用セッションで共有するカート（US-04）。画面を開いたときに取得し、
// 他の端末での変更は WebSocket の CART_UPDATED（カート全体）で置き換える。
// 自分の端末で変更したときは、API が返す更新後のカートを setCart に渡す。
// 利用が終了していたら（SESSION_CLOSED）、利用終了・エラー画面（SC-C-07）へ移動する。
// options.onMessage(message) と options.onConnect() を渡すと、同じ接続で受け取った
// カート以外の通知（ORDER_PLACED など）と接続・再接続を画面側でも扱える
export function useSharedCart(tableToken, options = {}) {
  const sessionToken = loadSessionToken(tableToken)
  const { redirectIfClosed } = useClosedRedirect(tableToken)
  const cart = ref({ items: [], totalAmount: 0, taxAmount: 0 })
  // 最初の取得が終わるまで true
  const loading = ref(true)
  // 取得に失敗したときの ApiError（利用終了 SESSION_CLOSED など）
  const cartError = ref(null)

  // カートに入っている商品の点数（数量の合計）
  const itemCount = computed(() => cart.value.items.reduce((sum, item) => sum + item.quantity, 0))

  function setCart(value) {
    cart.value = value
  }

  async function reload() {
    try {
      cart.value = await fetchCart(sessionToken)
      cartError.value = null
    } catch (error) {
      if (redirectIfClosed(error)) {
        return
      }
      cartError.value = error instanceof ApiError ? error : new Error(String(error))
    }
  }

  let unsubscribe = null

  onMounted(async () => {
    // トークンが無いときも API を呼び、UNAUTHORIZED のメッセージを表示する
    const firstLoad = reload()
    if (sessionToken) {
      subscribe()
    }
    await firstLoad
    loading.value = false
  })

  function subscribe() {
    // 再接続のたびに取得し直し、切断中に届かなかった変更を補う
    unsubscribe = subscribeSessionTopic(sessionToken, {
      onConnect: () => {
        reload()
        options.onConnect?.()
      },
      onMessage: (message) => {
        if (message.type === 'CART_UPDATED') {
          cart.value = message.data
        } else if (message.type === 'SESSION_CLOSED') {
          // 取得し直すと SESSION_CLOSED になり、利用終了画面へ移動する（US-09）
          reload()
        }
        options.onMessage?.(message)
      },
    })
  }

  onUnmounted(() => {
    unsubscribe?.()
  })

  return { sessionToken, cart, loading, cartError, itemCount, setCart, reload }
}
