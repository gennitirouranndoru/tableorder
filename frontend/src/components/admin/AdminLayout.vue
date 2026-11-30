<script setup>
import { onBeforeUnmount, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElNotification } from 'element-plus'
import 'element-plus/es/components/notification/style/css'
import ja from 'element-plus/es/locale/lang/ja'
import { useAdminAuthStore } from '../../stores/adminAuth'
import { useNotificationSound } from '../../composables/useNotificationSound'
import { subscribeAdminTopic } from '../../realtime/adminTopic'
import { CALL_TYPES } from '../../utils/labels'

// 店舗側の共通レイアウト（左のメニュー、上のヘッダー）。
// 新規注文・呼び出しの通知は、どの店舗側の画面を開いていても出す（US-13、US-15）

// 通知は 5 秒で自動的に閉じる
const NOTIFICATION_DURATION_MS = 5000

const NAV_ITEMS = [
  { path: '/admin', label: 'ダッシュボード' },
  { path: '/admin/orders', label: '注文一覧' },
  { path: '/admin/menu', label: 'メニュー管理' },
  { path: '/admin/tables', label: 'テーブル管理' },
  { path: '/admin/stats', label: '売上統計' },
  { path: '/admin/settings', label: '設定' },
]

const route = useRoute()
const router = useRouter()
const adminAuthStore = useAdminAuthStore()
const {
  supported: soundSupported,
  enabled: soundEnabled,
  enable: enableSound,
  play: playSound,
} = useNotificationSound()

// ルートが登録されていない画面は、メニューで選べないようにする
function isRouteAvailable(path) {
  return router.resolve(path).matched.length > 0
}

async function handleLogout() {
  try {
    await adminAuthStore.logout()
  } catch {
    // 通信に失敗しても画面上はログアウトしたものとして扱う
  }
  await router.replace({ name: 'admin-login' })
}

function notifyCall(call) {
  ElNotification({
    title: `${call.tableName} 呼び出し`,
    message: CALL_TYPES[call.callType]?.label ?? call.callType,
    type: 'warning',
    duration: NOTIFICATION_DURATION_MS,
  })
  playSound()
}

function notifyOrder(order) {
  ElNotification({
    title: `${order.tableName} 新しい注文`,
    message: order.items.map((item) => `${item.dishName} ×${item.quantity}`).join('、'),
    type: 'success',
    duration: NOTIFICATION_DURATION_MS,
  })
  playSound()
}

let unsubscribe = null

onMounted(() => {
  unsubscribe = subscribeAdminTopic({
    onMessage: (message) => {
      if (message.type === 'CALL_CREATED') {
        notifyCall(message.data)
      } else if (message.type === 'ORDER_PLACED') {
        notifyOrder(message.data)
      }
    },
  })
})

onBeforeUnmount(() => {
  unsubscribe?.()
})
</script>

<template>
  <!-- Element Plus の部品（日付選択のカレンダーなど）の文言を日本語にする -->
  <el-config-provider :locale="ja">
    <el-container style="min-height: 100vh">
      <el-aside width="220px">
        <el-space :size="8" style="padding: 16px">
          <el-image src="/mikazuki-mark.svg" alt="" style="width: 32px; height: 32px" />
          <el-text tag="b">三日月ハンバーガー</el-text>
        </el-space>
        <el-menu :default-active="route.path" router aria-label="店舗メニュー">
          <el-menu-item
            v-for="item in NAV_ITEMS"
            :key="item.path"
            :index="item.path"
            :disabled="!isRouteAvailable(item.path)"
          >
            {{ item.label }}
          </el-menu-item>
        </el-menu>
      </el-aside>

      <el-container>
        <el-header style="display: flex; align-items: center; justify-content: space-between">
          <el-text size="large" tag="h1">{{ route.meta.title }}</el-text>
          <el-space>
            <el-button
              v-if="soundSupported && !soundEnabled"
              type="primary"
              plain
              @click="enableSound"
            >
              通知音を有効にする
            </el-button>
            <el-button text @click="handleLogout">ログアウト</el-button>
          </el-space>
        </el-header>
        <el-main style="background: var(--el-bg-color-page)">
          <RouterView />
        </el-main>
      </el-container>
    </el-container>
  </el-config-provider>
</template>
