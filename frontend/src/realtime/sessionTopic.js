import { Client } from '@stomp/stompjs'

// セッション向けトピック（技術設計書 10 章）の購読。同じ利用セッションの端末に、
// カートの変更（CART_UPDATED）や注文確定（ORDER_PLACED）が届く。
// 切断されたら自動で再接続する

const SESSION_TOPIC_PREFIX = '/topic/sessions/'
const RECONNECT_DELAY_MS = 5000

function brokerUrl() {
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocol}//${window.location.host}/ws`
}

// listener は { onMessage(message), onConnect() }。message は { type, data }。
// onConnect は接続・再接続のたびに呼ばれる。切断中に取りこぼした通知を補うため、
// 呼び出し側はここで最新状態を取り直す（技術設計書 10.1）。
// 戻り値の関数を呼ぶと購読をやめて切断する
export function subscribeSessionTopic(sessionToken, listener) {
  const client = new Client({
    brokerURL: brokerUrl(),
    reconnectDelay: RECONNECT_DELAY_MS,
    onConnect: () => {
      client.subscribe(SESSION_TOPIC_PREFIX + sessionToken, (frame) => {
        let message
        try {
          message = JSON.parse(frame.body)
        } catch {
          return
        }
        listener.onMessage?.(message)
      })
      listener.onConnect?.()
    },
  })
  client.activate()
  return () => {
    client.deactivate()
  }
}
