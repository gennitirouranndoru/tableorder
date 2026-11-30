import { defineStore } from 'pinia'
import { ref } from 'vue'
import * as adminAuthApi from '../api/adminAuth'
import { ApiError } from '../api/http'

// 店舗側のログイン状態（US-10）。ログインしているかの判定はサーバーが行い、
// ここでは画面の移動（ルーターのガード）や表示の切り替えに使うため、確認した結果を覚えておく
export const useAdminAuthStore = defineStore('adminAuth', () => {
  const loggedIn = ref(false)
  // サーバーにログイン状態を確認済みか
  const checked = ref(false)

  // ログイン状態を確認する。あわせて CSRF Cookie を受け取る
  async function checkLogin() {
    try {
      const data = await adminAuthApi.fetchMe()
      loggedIn.value = data?.loggedIn === true
    } catch (error) {
      if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
        loggedIn.value = false
      } else {
        throw error
      }
    }
    checked.value = true
    return loggedIn.value
  }

  // 未確認のときだけサーバーに問い合わせる。通信に失敗したら未ログインとして扱う
  async function ensureChecked() {
    if (checked.value) {
      return loggedIn.value
    }
    try {
      return await checkLogin()
    } catch {
      return false
    }
  }

  async function login(password) {
    await adminAuthApi.login(password)
    loggedIn.value = true
    checked.value = true
  }

  async function logout() {
    try {
      await adminAuthApi.logout()
    } finally {
      loggedIn.value = false
    }
  }

  return { loggedIn, checked, checkLogin, ensureChecked, login, logout }
})
