import { Client } from '@stomp/stompjs'
import { ref } from 'vue'

// 店舗向けトピック（技術設計書 10 章）の購読。店舗側の画面全体で 1 本の接続を共有する。
// 購読者が 1 人以上いる間だけ接続し、切断されたら自動で再接続する。

const ADMIN_TOPIC = '/topic/admin'
const RECONNECT_DELAY_MS = 5000

// 'connecting'：接続中、'connected'：接続済み、'disconnected'：切断（再接続を待っている）
export const adminTopicStatus = ref('connecting')

const listeners = new Set()
let client = null

function brokerUrl() {
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocol}//${window.location.host}/ws`
}

function notifyMessage(frame) {
  let message
  try {
    message = JSON.parse(frame.body)
  } catch {
    // 形式が正しくない通知は無視する
    return
  }
  listeners.forEach((listener) => listener.onMessage?.(message))
}

function activate() {
  const stompClient = new Client({
    brokerURL: brokerUrl(),
    reconnectDelay: RECONNECT_DELAY_MS,
    onConnect: () => {
      adminTopicStatus.value = 'connected'
      stompClient.subscribe(ADMIN_TOPIC, notifyMessage)
      // 切断中に取りこぼした通知を補うため、購読者に最新状態を取り直させる
      listeners.forEach((listener) => listener.onConnect?.())
    },
    onWebSocketClose: () => {
      // 購読をやめて閉じた古い接続の切断で、新しい接続の状態を上書きしない
      if (client === stompClient) {
        adminTopicStatus.value = 'disconnected'
      }
    },
  })
  client = stompClient
  adminTopicStatus.value = 'connecting'
  stompClient.activate()
}

// listener は { onMessage(message), onConnect() }。onConnect は接続・再接続のたびに呼ばれる。
// 戻り値の関数を呼ぶと購読をやめる
export function subscribeAdminTopic(listener) {
  listeners.add(listener)
  if (!client) {
    activate()
  }
  return () => {
    listeners.delete(listener)
    if (listeners.size === 0 && client) {
      const stompClient = client
      client = null
      adminTopicStatus.value = 'connecting'
      stompClient.deactivate()
    }
  }
}
