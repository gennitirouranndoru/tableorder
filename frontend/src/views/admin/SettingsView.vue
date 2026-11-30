<script setup>
import { reactive, ref } from 'vue'
import { changePassword } from '../../api/adminAuth'
import { ApiError } from '../../api/http'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { countCharacters } from '../../utils/text'

// 設定画面（SC-S-08）。パスワードを変更する（US-11）

// 新しいパスワードの文字数の下限（US-11）。サーバーでも同じ検証をする
const MIN_PASSWORD_LENGTH = 8

const handleLoginExpired = useAdminLoginExpired()

const form = reactive({ currentPassword: '', newPassword: '', confirmPassword: '' })
const fieldErrors = reactive({ currentPassword: '', newPassword: '', confirmPassword: '' })
const submitting = ref(false)
// 画面上部に出す結果。{ type: 'success' | 'error', message }
const result = ref(null)

function clearErrors() {
  fieldErrors.currentPassword = ''
  fieldErrors.newPassword = ''
  fieldErrors.confirmPassword = ''
}

// 送信前に画面で確かめる。確認用の一致は画面だけで照合する
function validate() {
  if (form.currentPassword === '') {
    fieldErrors.currentPassword = '現在のパスワードを入力してください'
  }
  if (countCharacters(form.newPassword) < MIN_PASSWORD_LENGTH) {
    fieldErrors.newPassword = `${MIN_PASSWORD_LENGTH} 文字以上で入力してください`
  }
  if (form.confirmPassword !== form.newPassword) {
    fieldErrors.confirmPassword = '確認用のパスワードが一致しません'
  }
  return !fieldErrors.currentPassword && !fieldErrors.newPassword && !fieldErrors.confirmPassword
}

async function submit() {
  if (submitting.value) {
    return
  }
  clearErrors()
  result.value = null
  if (!validate()) {
    return
  }

  submitting.value = true
  try {
    await changePassword(form.currentPassword, form.newPassword)
    form.currentPassword = ''
    form.newPassword = ''
    form.confirmPassword = ''
    result.value = {
      type: 'success',
      message: 'パスワードを変更しました。次回のログインから新しいパスワードを使ってください。',
    }
  } catch (error) {
    if (!(error instanceof ApiError)) {
      throw error
    }
    if (error.code === 'UNAUTHORIZED') {
      await handleLoginExpired()
      return
    }
    if (error.code === 'INVALID_PASSWORD') {
      // 現在のパスワードの誤りはログインの失敗として数えられる
      form.currentPassword = ''
      fieldErrors.currentPassword = 'パスワードが正しくありません'
      result.value = { type: 'error', message: 'パスワードは変更されていません。' }
      return
    }
    if (error.code === 'VALIDATION_ERROR') {
      for (const field of error.data?.fields ?? []) {
        if (field.field in fieldErrors) {
          fieldErrors[field.field] = field.message
        }
      }
    }
    // LOGIN_LOCKED など。ロック中でもログイン状態は続くため、サーバーの文言をそのまま出す
    result.value = { type: 'error', message: `パスワードは変更されていません。${error.message}` }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-alert
    v-if="result"
    :title="result.message"
    :type="result.type"
    show-icon
    :closable="false"
    style="margin-bottom: 16px"
  />

  <el-card shadow="never" style="max-width: 560px">
    <template #header>
      <el-text tag="b">パスワード変更</el-text>
    </template>
    <el-text tag="p" type="info" size="small" style="margin-bottom: 16px">
      店舗の管理画面にログインするためのパスワードです。初期パスワードのまま運用しないでください。
    </el-text>

    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item label="現在のパスワード" required :error="fieldErrors.currentPassword">
        <el-input
          v-model="form.currentPassword"
          type="password"
          autocomplete="current-password"
          show-password
        />
      </el-form-item>
      <el-form-item label="新しいパスワード" required :error="fieldErrors.newPassword">
        <el-input
          v-model="form.newPassword"
          type="password"
          autocomplete="new-password"
          show-password
        />
        <el-text v-if="!fieldErrors.newPassword" type="info" size="small">
          {{ MIN_PASSWORD_LENGTH }} 文字以上
        </el-text>
      </el-form-item>
      <el-form-item
        label="新しいパスワード（確認用）"
        required
        :error="fieldErrors.confirmPassword"
      >
        <el-input
          v-model="form.confirmPassword"
          type="password"
          autocomplete="new-password"
          show-password
        />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="submitting">変更する</el-button>
    </el-form>
  </el-card>
</template>
