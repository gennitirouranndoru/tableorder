<script setup>
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAdminAuthStore } from '../../stores/adminAuth'
import { ApiError } from '../../api/http'

// ログイン画面（SC-S-01）。パスワードでログインする（US-10）。
// 連続して失敗するとサーバーがロックし（US-10 受け入れ条件 3、7）、解除されるまで入力できなくする

const DASHBOARD_PATH = '/admin'
// 画面の文言は US-10 受け入れ条件 2 に合わせて固定する
const INVALID_PASSWORD_MESSAGE = 'パスワードが正しくありません'

const route = useRoute()
const router = useRouter()
const adminAuthStore = useAdminAuthStore()

const formRef = ref()
const passwordInputRef = ref()
const form = reactive({ password: '' })
const rules = {
  password: [{ required: true, message: 'パスワードを入力してください', trigger: 'submit' }],
}

const submitting = ref(false)
const errorMessage = ref('')
const lockedUntil = ref(null)
let unlockTimer = 0

const locked = computed(() => lockedUntil.value !== null)

const timeFormatter = new Intl.DateTimeFormat('ja-JP', {
  timeZone: 'Asia/Tokyo',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})
const dateTimeFormatter = new Intl.DateTimeFormat('ja-JP', {
  timeZone: 'Asia/Tokyo',
  month: 'numeric',
  day: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})
const dateKeyFormatter = new Intl.DateTimeFormat('ja-JP', {
  timeZone: 'Asia/Tokyo',
  dateStyle: 'short',
})

// ロック時間は最長 24 時間のため、解除が翌日以降なら日付も表示する
function formatUnlockTime(until) {
  const sameDay = dateKeyFormatter.format(until) === dateKeyFormatter.format(new Date())
  return sameDay ? timeFormatter.format(until) : dateTimeFormatter.format(until)
}

// ロック時間は失敗が続くほど長くなるため、文言はサーバーのメッセージを使う
function lockMessage(message, until) {
  return `${message}。\n${formatUnlockTime(until)}までお待ちください。`
}

// ロック期限まで入力を止め、期限が来たら自動で解除する
function applyLock(message, lockedUntilText) {
  const until = new Date(lockedUntilText)
  window.clearTimeout(unlockTimer)
  if (Number.isNaN(until.getTime()) || until.getTime() <= Date.now()) {
    lockedUntil.value = null
    return
  }
  lockedUntil.value = until
  errorMessage.value = lockMessage(message, until)
  unlockTimer = window.setTimeout(() => {
    lockedUntil.value = null
    errorMessage.value = ''
  }, until.getTime() - Date.now())
}

// ログイン後の移動先。店舗側の画面以外には移動しない
function redirectPath() {
  const redirect = route.query.redirect
  if (typeof redirect === 'string' && /^\/admin(\/|$)/.test(redirect)) {
    return redirect
  }
  return DASHBOARD_PATH
}

async function handleSubmit() {
  if (locked.value || submitting.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }

  submitting.value = true
  errorMessage.value = ''
  try {
    await adminAuthStore.login(form.password)
    form.password = ''
    await router.replace(redirectPath())
  } catch (error) {
    form.password = ''
    if (error instanceof ApiError && error.code === 'LOGIN_LOCKED') {
      applyLock(error.message, error.data?.lockedUntil)
      // ロック期限がすでに過ぎている（端末の時計のずれなど）ときは、メッセージだけ表示する
      if (!locked.value) {
        errorMessage.value = error.message
      }
    } else if (error instanceof ApiError && error.code === 'INVALID_PASSWORD') {
      errorMessage.value = INVALID_PASSWORD_MESSAGE
    } else if (error instanceof ApiError) {
      errorMessage.value = error.message
    } else {
      throw error
    }
    if (!locked.value) {
      passwordInputRef.value?.focus()
    }
  } finally {
    submitting.value = false
  }
}

onBeforeUnmount(() => {
  window.clearTimeout(unlockTimer)
})
</script>

<template>
  <main class="login-page">
    <el-card class="login-card" shadow="always">
      <template #header>
        <el-space :size="12">
          <el-image src="/mikazuki-mark.svg" alt="" style="width: 40px; height: 40px" />
          <el-text size="large" tag="b">三日月ハンバーガー 店舗管理</el-text>
        </el-space>
      </template>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        size="large"
        @submit.prevent="handleSubmit"
      >
        <el-form-item label="管理者パスワード" prop="password">
          <el-input
            ref="passwordInputRef"
            v-model="form.password"
            type="password"
            autocomplete="current-password"
            show-password
            autofocus
            :disabled="locked"
          />
        </el-form-item>

        <el-form-item v-if="errorMessage">
          <el-alert
            :title="errorMessage"
            type="error"
            show-icon
            :closable="false"
            style="white-space: pre-line"
          />
        </el-form-item>

        <el-button
          type="primary"
          native-type="submit"
          :loading="submitting"
          :disabled="locked"
          style="width: 100%"
        >
          ログイン
        </el-button>
      </el-form>
    </el-card>
  </main>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--el-bg-color-page);
}

.login-card {
  width: min(100%, 400px);
}
</style>
