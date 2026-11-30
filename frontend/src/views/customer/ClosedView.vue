<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError } from '../../api/http'
import { fetchCurrentSession, fetchTable } from '../../api/customerSession'
import { loadSessionToken } from '../../utils/sessionToken'

// 利用終了・エラー画面（SC-C-07、F-C-01、F-C-09）。注文の操作は置かない。
// ・会計済み・強制クローズ済み：「ご利用ありがとうございました」（US-09 受け入れ条件 1）
// ・無効な QR コード（?reason=invalid）：「この QR コードは無効です」（US-01 受け入れ条件 3）
// 店舗側で利用セッションを再開した後に再読み込みした場合は、メニューに戻る（US-09 受け入れ条件 3）
const route = useRoute()
const router = useRouter()
const tableToken = route.params.tableToken
const invalid = route.query.reason === 'invalid'

const loading = ref(!invalid)
// 利用終了・無効な QR コード以外のエラー（QR コード未読み取り、通信失敗など）のメッセージ
const errorMessage = ref('')
const tableName = ref('')

onMounted(async () => {
  if (invalid) {
    return
  }
  try {
    await fetchCurrentSession(loadSessionToken(tableToken))
    // 利用セッションが OPEN に戻っている（再開された）
    await router.replace({ name: 'customer-menu', params: { tableToken } })
    return
  } catch (error) {
    if (!(error instanceof ApiError && error.code === 'SESSION_CLOSED')) {
      errorMessage.value = error instanceof ApiError ? error.message : String(error)
    }
  }
  try {
    tableName.value = (await fetchTable(tableToken)).tableName
  } catch {
    // テーブル名は表示だけに使うため、取得できなくても利用終了の表示はする
  }
  loading.value = false
})
</script>

<template>
  <van-loading v-if="loading" class="closed-loading" vertical>読み込み中...</van-loading>
  <van-empty v-else-if="errorMessage" image="error" :description="errorMessage" />
  <main v-else class="closed">
    <header class="closed-header">
      <img class="store-mark" src="/mikazuki-mark.svg" alt="" />
      <p class="store-name">三日月ハンバーガー</p>
      <p v-if="!invalid && tableName" class="table-name">テーブル {{ tableName }}</p>
    </header>

    <section v-if="invalid">
      <h1>この QR コードは無効です。<br />店員にお声がけください</h1>
      <p class="lead">注文はできません。</p>
    </section>
    <section v-else>
      <h1>ご利用ありがとう<br />ございました</h1>
      <p class="lead">この画面では注文できません。</p>
    </section>
  </main>
</template>

<style scoped>
.closed {
  max-width: 430px;
  margin: 0 auto;
  padding: 28px 20px;
  text-align: center;
}

.closed-header p {
  margin: 4px 0 0;
}

.store-mark {
  width: 44px;
  height: 44px;
}

.table-name {
  font-size: 12px;
  color: var(--van-text-color-2);
}

.closed h1 {
  margin: 32px 0 0;
  font-size: 24px;
  line-height: 1.4;
}

.lead {
  margin: 8px 0 0;
  font-size: 14px;
  color: var(--van-text-color-2);
}

.closed-loading {
  padding-top: 40vh;
}
</style>
