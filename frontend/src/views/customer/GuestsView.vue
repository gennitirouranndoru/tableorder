<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import 'vant/es/toast/style'
import { ApiError } from '../../api/http'
import { fetchTable, startOrJoinSession } from '../../api/customerSession'
import { saveSessionToken } from '../../utils/sessionToken'
import { useClosedRedirect } from '../../composables/useClosedRedirect'

// 人数入力（SC-C-01、US-01）。人数の範囲は US-01
const MAX_GUEST_COUNT = 20
const guestCounts = Array.from({ length: MAX_GUEST_COUNT }, (_, index) => index + 1)

const route = useRoute()
const router = useRouter()
const tableToken = route.params.tableToken
const { redirectIfClosed } = useClosedRedirect(tableToken)

const loading = ref(true)
const errorMessage = ref('')
const tableName = ref('')
const selectedGuestCount = ref(null)
const submitting = ref(false)

onMounted(async () => {
  try {
    const table = await fetchTable(tableToken)
    // 利用中・会計待ちのテーブルでは人数入力を省略する。読み取り先に戻して参加させる（US-02）
    if (table.displayStatus !== 'VACANT') {
      await router.replace({ name: 'customer-entry', params: { tableToken } })
      return
    }
    tableName.value = table.tableName
  } catch (error) {
    if (!redirectIfClosed(error)) {
      errorMessage.value = error instanceof ApiError ? error.message : String(error)
    }
  } finally {
    loading.value = false
  }
})

async function start() {
  submitting.value = true
  try {
    // 同時に別の端末が開始していた場合は参加（JOIN）になり、同じくメニューへ移動する
    const session = await startOrJoinSession(tableToken, selectedGuestCount.value)
    saveSessionToken(tableToken, session.sessionToken)
    await router.replace({ name: 'customer-menu', params: { tableToken } })
  } catch (error) {
    // 入力中に QR コードが再発行された場合などは、利用終了・エラー画面へ移動する
    if (!redirectIfClosed(error)) {
      showToast(error instanceof ApiError ? error.message : String(error))
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <van-loading v-if="loading" class="guests-loading" vertical>読み込み中...</van-loading>
  <!-- 利用終了・無効な QR コードは利用終了・エラー画面（SC-C-07）へ移動する。それ以外のエラーはここに表示する -->
  <van-empty v-else-if="errorMessage" image="error" :description="errorMessage" />
  <div v-else class="guests">
    <header class="guests-header">
      <img class="store-mark" src="/mikazuki-mark.svg" alt="" />
      <p>三日月ハンバーガー</p>
      <h2>テーブル {{ tableName }}</h2>
    </header>

    <h1>何名でご利用ですか？</h1>
    <p>1名から{{ MAX_GUEST_COUNT }}名まで選べます。</p>
    <div class="guest-grid" role="group" aria-label="人数">
      <van-button
        v-for="count in guestCounts"
        :key="count"
        :type="selectedGuestCount === count ? 'primary' : 'default'"
        :aria-label="`${count}名`"
        :aria-pressed="selectedGuestCount === count"
        @click="selectedGuestCount = count"
      >
        {{ count }}
      </van-button>
    </div>

    <van-button
      class="start-button"
      type="primary"
      block
      :disabled="selectedGuestCount === null"
      :loading="submitting"
      @click="start"
    >
      はじめる
    </van-button>
  </div>
</template>

<style scoped>
.guests {
  max-width: 430px;
  margin: 0 auto;
  padding: 24px 16px;
  text-align: center;
}

.store-mark {
  width: 44px;
  height: 44px;
}

.guest-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 8px;
}

.start-button {
  margin-top: 24px;
}

.guests-loading {
  padding-top: 40vh;
}
</style>
