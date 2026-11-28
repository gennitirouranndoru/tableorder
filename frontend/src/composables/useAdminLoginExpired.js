import { useRoute, useRouter } from 'vue-router'
import { useAdminAuthStore } from '../stores/adminAuth'

// 店舗側の API が UNAUTHORIZED（ログイン期限切れなど）を返したときの処理。
// ログイン画面へ移動し、ログイン後に今の画面へ戻す
export function useAdminLoginExpired() {
  const route = useRoute()
  const router = useRouter()
  const adminAuthStore = useAdminAuthStore()

  return async function handleLoginExpired() {
    adminAuthStore.loggedIn = false
    await router.replace({ name: 'admin-login', query: { redirect: route.fullPath } })
  }
}
