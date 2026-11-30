<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError } from '../../api/http'
import { fetchTable, startOrJoinSession } from '../../api/customerSession'
import { saveSessionToken } from '../../utils/sessionToken'
import { useClosedRedirect } from '../../composables/useClosedRedirect'

// QR コードの読み取り先（技術設計書 6.2）。保存済みのトークンにかかわらずテーブルの最新状態を確認し（8.2）、
// 空席なら人数入力へ、利用中・会計待ちなら既存のセッションに参加してメニューへ移動する（US-01、US-02）
const route = useRoute()
const router = useRouter()
const tableToken = route.params.tableToken
const { redirectIfClosed } = useClosedRedirect(tableToken)

const loading = ref(true)
const errorMessage = ref('')

async function dispatch() {
  loading.value = true
  errorMessage.value = ''
  try {
    const table = await fetchTable(tableToken)
    if (table.displayStatus === 'VACANT') {
      await router.replace({ name: 'customer-guests', params: { tableToken } })
      return
    }
    const session = await startOrJoinSession(tableToken)
    saveSessionToken(tableToken, session.sessionToken)
    await router.replace({ name: 'customer-menu', params: { tableToken } })
  } catch (error) {
    // 状態を確認した直後に会計済みになり、人数が必要になった場合
    if (error instanceof ApiError && error.code === 'VALIDATION_ERROR') {
      await router.replace({ name: 'customer-guests', params: { tableToken } })
      return
    }
    if (redirectIfClosed(error)) {
      return
    }
    errorMessage.value = error instanceof ApiError ? error.message : String(error)
    loading.value = false
  }
}

onMounted(dispatch)
</script>

<template>
  <van-loading v-if="loading" class="entry-loading" vertical>読み込み中...</van-loading>
  <!-- 利用終了・無効な QR コードは利用終了・エラー画面（SC-C-07）へ移動する。それ以外のエラーはここに表示する -->
  <van-empty v-else image="error" :description="errorMessage" />
</template>

<style scoped>
.entry-loading {
  padding-top: 40vh;
}
</style>
