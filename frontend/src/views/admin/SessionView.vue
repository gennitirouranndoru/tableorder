<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import { fetchDashboard } from '../../api/adminDashboard'
import {
  checkoutSession,
  fetchSessionDetail,
  forceCloseSession,
  reopenLastSession,
} from '../../api/adminSessions'
import { ApiError } from '../../api/http'
import CancelOrderItemDialog from '../../components/admin/CancelOrderItemDialog.vue'
import Receipt from '../../components/admin/Receipt.vue'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { adminTopicStatus, subscribeAdminTopic } from '../../realtime/adminTopic'
import { formatElapsed, formatFileDateTime, formatTime, formatYen } from '../../utils/format'
import { printDocument } from '../../utils/print'
import { DISPLAY_STATUSES, SESSION_STATUSES } from '../../utils/labels'

// テーブル詳細・会計画面（SC-S-04）。利用セッションの注文明細と合計を表示する（US-16 受け入れ条件 1）。
// 終了済みのセッションも表示する。注文明細の取消（US-14）、会計伝票の表示・出力（US-26）、会計（US-16）・強制クローズ（US-17）・再開（US-18）を行う。
// 初期表示と再接続時は REST API で取得し、このテーブルに関する通知が来たら取り直す

const ELAPSED_REFRESH_MS = 30000

const route = useRoute()
const handleLoginExpired = useAdminLoginExpired()

const session = ref(null)
const loading = ref(true)
const loadError = ref('')
const notFound = ref(false)
const nowMillis = ref(Date.now())

const sessionId = computed(() => Number(route.params.sessionId))
const isOpen = computed(() => session.value?.status === 'OPEN')

// 古いリクエストの結果で新しい結果を上書きしないための番号
let loadSequence = 0

async function loadSession() {
  const sequence = ++loadSequence
  try {
    const data = await fetchSessionDetail(sessionId.value)
    if (sequence !== loadSequence) {
      return
    }
    session.value = data
    loadError.value = ''
    notFound.value = false
  } catch (error) {
    if (sequence !== loadSequence) {
      return
    }
    if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
      await handleLoginExpired()
      return
    }
    if (error instanceof ApiError && error.code === 'NOT_FOUND') {
      session.value = null
      notFound.value = true
      return
    }
    loadError.value = error instanceof ApiError ? error.message : String(error)
  } finally {
    if (sequence === loadSequence) {
      loading.value = false
    }
  }
}

// このテーブルの状態・合計が変わった（注文・取消・会計・強制クローズ・再開）、
// またはこのセッションに注文が入ったら取り直す
function handleMessage(message) {
  if (!session.value) {
    return
  }
  if (message.type === 'TABLE_STATUS_CHANGED' && message.data.tableId === session.value.tableId) {
    loadSession()
  } else if (
    message.type === 'ORDER_PLACED' &&
    message.data.sessionId === session.value.sessionId
  ) {
    loadSession()
  }
}

// 一部だけ取り消した明細は「1（2点中1点取消）」、すべて取り消した明細は元の数量を表示する
function isFullyCancelled(item) {
  return item.effectiveQuantity === 0
}

// 取消できるのは、利用セッションが会計前で、有効数量が残っている明細（US-14 受け入れ条件 1）
function canCancel(item) {
  return isOpen.value && item.effectiveQuantity > 0
}

// ---- 注文明細の取消（US-14）。合計金額が変わるため、成功後は明細ごと取り直す ----

const cancelDialog = reactive({
  visible: false,
  item: null,
})

function openCancelDialog(item) {
  cancelDialog.item = item
  cancelDialog.visible = true
}

function isPartiallyCancelled(item) {
  return item.cancelledQuantity > 0 && item.effectiveQuantity > 0
}

const orderCountText = computed(
  () => `注文 ${session.value?.orders.length ?? 0}件（注文時刻順）。価格は税込です。`,
)

// 終了済みのとき「直前の利用（18:48〜19:36）は会計済みです。」のように表示する
const closedText = computed(() => {
  if (!session.value || isOpen.value) {
    return ''
  }
  const period = `${formatTime(session.value.startedAt)}〜${formatTime(session.value.closedAt)}`
  const statusLabel = SESSION_STATUSES[session.value.status]?.label ?? session.value.status
  return `この利用（${period}）は${statusLabel}です。`
})

// 別のセッションの詳細へ移動したときは、表示を消してから取り直す
watch(sessionId, () => {
  session.value = null
  loading.value = true
  loadSession()
})

// ---- 会計（US-16 受け入れ条件 2）・強制クローズ（US-17）・再開（US-18）。確認ダイアログで確定してから実行する ----

const SESSION_ACTIONS = {
  checkout: {
    title: '会計済みにしますか？',
    note: 'レジでの精算が終わってから確定してください。利用が終了し、テーブルは空席に戻ります。',
    confirmLabel: '会計済みにする',
    buttonType: 'primary',
    successMessage: '会計済みにしました',
    request: (target) => checkoutSession(target.sessionId),
  },
  forceClose: {
    title: '強制クローズしますか？',
    note: '会計せずに利用を終了し、テーブルは空席に戻ります。この利用は売上統計に含まれません。',
    confirmLabel: '強制クローズする',
    buttonType: 'danger',
    successMessage: '利用を終了しました',
    request: (target) => forceCloseSession(target.sessionId),
  },
  // 再開できるのはテーブルで最後に終了したセッションだけなので、canReopen のときは表示中のセッションが再開される
  reopen: {
    title: '直前の利用を再開しますか？',
    note: 'テーブルが利用中に戻り、お客様の端末から引き続き注文できます。再び会計済みにするまで、この利用は売上統計に含まれません。',
    confirmLabel: '再開する',
    buttonType: 'primary',
    successMessage: '利用を再開しました',
    request: (target) => reopenLastSession(target.tableId),
  },
}

// 操作の結果、画面の内容が古かったと分かるエラー。表示を取り直す
const STALE_ERROR_CODES = ['ALREADY_CLOSED', 'NOT_FOUND', 'REOPEN_NOT_ALLOWED']

const actionDialog = reactive({
  visible: false,
  action: null,
  submitting: false,
})

const dialogAction = computed(() => SESSION_ACTIONS[actionDialog.action] ?? null)

function openActionDialog(action) {
  actionDialog.action = action
  actionDialog.visible = true
}

async function submitAction() {
  if (actionDialog.submitting) {
    return
  }
  const action = dialogAction.value
  actionDialog.submitting = true
  try {
    await action.request(session.value)
    actionDialog.visible = false
    ElMessage.success(action.successMessage)
    // 操作後の状態（テーブルの状態、終了日時、再開できるか）はサーバーから取り直す
    loadSession()
  } catch (error) {
    if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
      actionDialog.visible = false
      await handleLoginExpired()
      return
    }
    ElMessage.error(error instanceof ApiError ? error.message : String(error))
    if (error instanceof ApiError && STALE_ERROR_CODES.includes(error.code)) {
      actionDialog.visible = false
      loadSession()
    }
  } finally {
    actionDialog.submitting = false
  }
}

// ---- 再開できないときの理由（US-18 受け入れ条件 3） ----
// 明細 API は理由を返さないため、テーブルが空席でなければ「新しい利用が始まっている」と判断する。
// それ以外（削除済みのテーブル、最後に終了したセッションではない）はまとめて表示する

const tableInUse = computed(() => session.value?.displayStatus !== 'VACANT')

const reopenBlockedReason = computed(() =>
  tableInUse.value
    ? 'このテーブルでは新しい利用がすでに始まっているため、再開できません。'
    : 'この利用は再開できません。再開できるのは、削除されていないテーブルで最後に終了した利用だけです。',
)

// 新しい利用が始まっているとき、その利用の詳細へのリンクを出す。ID はダッシュボードの API から求める
const currentSessionId = ref(null)

async function loadCurrentSessionId(tableId) {
  try {
    const data = await fetchDashboard()
    currentSessionId.value =
      data.tables.find((table) => table.tableId === tableId)?.sessionId ?? null
  } catch {
    // リンクが出ないだけなので、エラーは表示しない
    currentSessionId.value = null
  }
}

watch(
  () => [session.value?.status, session.value?.displayStatus, session.value?.tableId],
  ([status, displayStatus, tableId]) => {
    currentSessionId.value = null
    if (status && status !== 'OPEN' && displayStatus !== 'VACANT') {
      loadCurrentSessionId(tableId)
    }
  },
)

// ---- 会計伝票（US-26）。ダイアログで表示し、印刷・PDF 保存する（技術設計書 6.7） ----

const receiptDialog = reactive({
  visible: false,
  // 会計伝票の日時。利用中は表示した時刻、終了済みは終了日時
  receiptAt: '',
})

// 印刷している間だけ、印刷用のコピーを body の直下に置く
const printingReceipt = ref(false)

function openReceiptDialog() {
  receiptDialog.receiptAt = isOpen.value ? new Date().toISOString() : session.value.closedAt
  receiptDialog.visible = true
}

async function printReceipt() {
  printingReceipt.value = true
  await nextTick()
  await printDocument(
    `会計伝票_${session.value.tableName}_${formatFileDateTime(receiptDialog.receiptAt)}`,
  )
  printingReceipt.value = false
}

let unsubscribe = null
let elapsedTimer = 0

onMounted(() => {
  loadSession()
  unsubscribe = subscribeAdminTopic({ onMessage: handleMessage, onConnect: loadSession })
  elapsedTimer = window.setInterval(() => {
    nowMillis.value = Date.now()
  }, ELAPSED_REFRESH_MS)
})

onBeforeUnmount(() => {
  unsubscribe?.()
  window.clearInterval(elapsedTimer)
})
</script>

<template>
  <div>
    <el-button link type="primary" style="margin-bottom: 12px" @click="$router.push('/admin')">
      ← ダッシュボードに戻る
    </el-button>

    <el-alert
      v-if="adminTopicStatus === 'disconnected'"
      title="リアルタイム更新が切断されています。自動で再接続します。"
      type="warning"
      show-icon
      :closable="false"
      style="margin-bottom: 16px"
    />
    <el-alert
      v-if="loadError"
      :title="loadError"
      type="error"
      show-icon
      :closable="false"
      style="margin-bottom: 16px"
    />

    <el-empty v-if="notFound" description="この利用は見つかりません" />

    <div v-else v-loading="loading">
      <template v-if="session">
        <el-space :size="12" style="margin-bottom: 16px">
          <el-text tag="b" size="large">{{ session.tableName }}</el-text>
          <el-tag :type="DISPLAY_STATUSES[session.displayStatus]?.tagType" effect="dark">
            {{ DISPLAY_STATUSES[session.displayStatus]?.label ?? session.displayStatus }}
          </el-tag>
        </el-space>

        <el-alert
          v-if="closedText"
          :title="closedText"
          type="info"
          show-icon
          :closable="false"
          style="margin-bottom: 16px"
        />

        <el-row :gutter="16">
          <el-col :span="16">
            <el-card shadow="never">
              <template #header>
                <el-space :size="12">
                  <el-text tag="b">注文明細</el-text>
                  <el-text type="info" size="small">{{ orderCountText }}</el-text>
                </el-space>
              </template>

              <el-empty v-if="session.orders.length === 0" description="注文はまだありません" />
              <el-space v-else direction="vertical" fill :size="16" style="width: 100%">
                <div v-for="order in session.orders" :key="order.orderId">
                  <el-text tag="p" style="margin-bottom: 4px">
                    {{ formatTime(order.orderedAt) }} のご注文
                  </el-text>
                  <el-table :data="order.items" row-key="orderItemId">
                    <el-table-column label="商品">
                      <template #default="{ row }">
                        <el-text :type="isFullyCancelled(row) ? 'info' : undefined">
                          <del v-if="isFullyCancelled(row)">{{ row.dishName }}</del>
                          <template v-else>{{ row.dishName }}</template>
                        </el-text>
                      </template>
                    </el-table-column>
                    <el-table-column label="単価" width="100" align="right">
                      <template #default="{ row }">{{ formatYen(row.unitPrice) }}</template>
                    </el-table-column>
                    <el-table-column label="数量" width="180" align="right">
                      <template #default="{ row }">
                        <el-text :type="isFullyCancelled(row) ? 'info' : undefined">
                          {{ isFullyCancelled(row) ? row.quantity : row.effectiveQuantity }}
                        </el-text>
                        <el-text v-if="isPartiallyCancelled(row)" type="info" size="small">
                          （{{ row.quantity }}点中{{ row.cancelledQuantity }}点取消）
                        </el-text>
                      </template>
                    </el-table-column>
                    <el-table-column label="金額" width="110" align="right">
                      <template #default="{ row }">
                        <el-text :type="isFullyCancelled(row) ? 'info' : undefined">
                          {{ formatYen(row.amount) }}
                        </el-text>
                      </template>
                    </el-table-column>
                    <el-table-column width="80" align="center">
                      <template #default="{ row }">
                        <el-tag v-if="isFullyCancelled(row)" type="info">取消</el-tag>
                        <el-button
                          v-else-if="canCancel(row)"
                          type="danger"
                          link
                          @click="openCancelDialog(row)"
                        >
                          取消
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>
              </el-space>
            </el-card>
          </el-col>

          <el-col :span="8">
            <el-card shadow="never">
              <template #header>
                <el-text tag="b">会計</el-text>
              </template>

              <el-descriptions :column="1" border>
                <el-descriptions-item label="人数">{{ session.guestCount }}名</el-descriptions-item>
                <el-descriptions-item label="利用開始">
                  {{ formatTime(session.startedAt) }}
                </el-descriptions-item>
                <el-descriptions-item v-if="isOpen" label="経過">
                  {{ formatElapsed(session.startedAt, nowMillis) }}
                </el-descriptions-item>
                <el-descriptions-item v-else label="終了">
                  {{ formatTime(session.closedAt) }}（{{
                    SESSION_STATUSES[session.status]?.label
                  }}）
                </el-descriptions-item>
                <el-descriptions-item label="税込合計">
                  <el-text tag="b" size="large">{{ formatYen(session.totalAmount) }}</el-text>
                </el-descriptions-item>
                <el-descriptions-item label="内消費税 10%">
                  {{ formatYen(session.taxAmount) }}
                </el-descriptions-item>
              </el-descriptions>

              <el-button style="width: 100%; margin-top: 16px" @click="openReceiptDialog">
                会計伝票を表示
              </el-button>

              <template v-if="isOpen">
                <el-button
                  type="primary"
                  size="large"
                  style="width: 100%; margin-top: 16px"
                  @click="openActionDialog('checkout')"
                >
                  会計済みにする
                </el-button>

                <el-divider />
                <el-text tag="p" type="info" size="small" style="margin-bottom: 8px">
                  いたずら注文や操作ミスのときは、会計せずに利用を終了できます。
                </el-text>
                <el-button type="danger" plain @click="openActionDialog('forceClose')">
                  強制クローズ
                </el-button>
              </template>

              <template v-else>
                <el-divider />
                <el-text tag="p" type="info" size="small" style="margin-bottom: 8px">
                  誤って会計済み・強制クローズにした場合は、元の人数・注文履歴のまま利用中に戻せます。
                </el-text>
                <el-button
                  type="primary"
                  size="large"
                  style="width: 100%"
                  :disabled="!session.canReopen"
                  @click="openActionDialog('reopen')"
                >
                  直前の利用を再開
                </el-button>
                <template v-if="!session.canReopen">
                  <el-text tag="p" type="danger" size="small" style="margin-top: 8px">
                    {{ reopenBlockedReason }}
                  </el-text>
                  <el-button
                    v-if="currentSessionId"
                    link
                    type="primary"
                    style="margin-top: 8px"
                    @click="$router.push(`/admin/sessions/${currentSessionId}`)"
                  >
                    現在の利用を開く →
                  </el-button>
                </template>
              </template>
            </el-card>
          </el-col>
        </el-row>
      </template>
    </div>

    <el-dialog
      v-model="actionDialog.visible"
      :title="dialogAction?.title"
      width="420px"
      :close-on-click-modal="!actionDialog.submitting"
    >
      <template v-if="session && dialogAction">
        <el-text tag="p" style="margin-bottom: 12px">
          {{ session.tableName }} {{ session.guestCount }}名 税込合計
          {{ formatYen(session.totalAmount) }}
        </el-text>
        <el-text type="info" size="small">{{ dialogAction.note }}</el-text>
      </template>
      <template #footer>
        <el-button :disabled="actionDialog.submitting" @click="actionDialog.visible = false">
          キャンセル
        </el-button>
        <el-button
          :type="dialogAction?.buttonType"
          :loading="actionDialog.submitting"
          @click="submitAction"
        >
          {{ dialogAction?.confirmLabel }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="receiptDialog.visible" title="会計伝票" width="360px">
      <Receipt v-if="session" :session="session" :receipt-at="receiptDialog.receiptAt" />
      <template #footer>
        <el-button @click="receiptDialog.visible = false">閉じる</el-button>
        <el-button type="primary" @click="printReceipt">印刷</el-button>
      </template>
    </el-dialog>

    <Teleport v-if="printingReceipt && session" to="body">
      <div class="receipt-print">
        <Receipt :session="session" :receipt-at="receiptDialog.receiptAt" />
      </div>
    </Teleport>

    <CancelOrderItemDialog
      v-model="cancelDialog.visible"
      :table-name="session?.tableName"
      :item="cancelDialog.item"
      @cancelled="loadSession"
      @stale="loadSession"
    />
  </div>
</template>
