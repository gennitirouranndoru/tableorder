<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import { cancelOrderItem, fetchTodayOrders } from '../../api/adminOrders'
import { ApiError } from '../../api/http'
import KitchenTicket from '../../components/admin/KitchenTicket.vue'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { adminTopicStatus, subscribeAdminTopic } from '../../realtime/adminTopic'
import { formatFileDateTime, formatTime } from '../../utils/format'
import { SESSION_STATUSES } from '../../utils/labels'
import { printDocument } from '../../utils/print'

// 注文一覧（SC-S-03）。当日の注文を新しい順に表示する（US-13）。
// 注文明細の取消（US-14）とキッチン伝票の出力（US-25、印刷または PDF 保存）を行う。
// 新しい注文の通知と通知音は共通レイアウトが出す

const handleLoginExpired = useAdminLoginExpired()

const orders = ref([])
const loading = ref(true)
const loadError = ref('')

// 古いリクエストの結果で新しい結果を上書きしないための番号
let loadSequence = 0

async function loadOrders() {
  const sequence = ++loadSequence
  try {
    const data = await fetchTodayOrders()
    if (sequence !== loadSequence) {
      return
    }
    orders.value = data.orders
    loadError.value = ''
  } catch (error) {
    if (sequence !== loadSequence) {
      return
    }
    if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
      await handleLoginExpired()
      return
    }
    loadError.value = error instanceof ApiError ? error.message : String(error)
  } finally {
    if (sequence === loadSequence) {
      loading.value = false
    }
  }
}

function addOrder(order) {
  if (orders.value.some((existing) => existing.orderId === order.orderId)) {
    return
  }
  orders.value = [order, ...orders.value]
}

// 会計・強制クローズ・再開で利用セッションの状態が変わったら、注文の状態表示を取り直す。
// changedTable.sessionId はそのテーブルで OPEN の利用セッション（空席は null）
function handleTableStatusChanged(changedTable) {
  const outdated = orders.value.some(
    (order) =>
      order.tableId === changedTable.tableId &&
      (order.sessionStatus === 'OPEN') !== (order.sessionId === changedTable.sessionId),
  )
  if (outdated) {
    loadOrders()
  }
}

function handleMessage(message) {
  if (message.type === 'ORDER_PLACED') {
    addOrder(message.data)
  } else if (message.type === 'TABLE_STATUS_CHANGED') {
    handleTableStatusChanged(message.data)
  }
}

// 取消できるのは、利用セッションが会計前で、有効数量が残っている明細
function canCancel(order, item) {
  return order.sessionStatus === 'OPEN' && item.effectiveQuantity > 0
}

// ---- 取消（US-14） ----

const cancelDialog = reactive({
  visible: false,
  order: null,
  item: null,
  quantity: 1,
  submitting: false,
})

function openCancelDialog(order, item) {
  cancelDialog.order = order
  cancelDialog.item = item
  cancelDialog.quantity = 1
  cancelDialog.visible = true
}

async function submitCancel() {
  if (cancelDialog.submitting) {
    return
  }
  const { item } = cancelDialog
  cancelDialog.submitting = true
  try {
    const data = await cancelOrderItem(item.orderItemId, cancelDialog.quantity)
    item.cancelledQuantity = data.cancelledQuantity
    item.effectiveQuantity = data.effectiveQuantity
    item.amount = data.amount
    cancelDialog.visible = false
    ElMessage.success('注文を取り消しました')
  } catch (error) {
    if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
      cancelDialog.visible = false
      await handleLoginExpired()
      return
    }
    ElMessage.error(error instanceof ApiError ? error.message : String(error))
    // 会計済みになった、明細が無いなど、画面の内容が古い場合は取り直す
    if (error instanceof ApiError && ['ALREADY_CLOSED', 'NOT_FOUND'].includes(error.code)) {
      cancelDialog.visible = false
      loadOrders()
    }
  } finally {
    cancelDialog.submitting = false
  }
}

// ---- キッチン伝票の出力（US-25）。PDF のファイル名の初期値は技術設計書 6.7 ----

const printingOrder = ref(null)

function hasPrintItems(order) {
  return order.items.some((item) => item.effectiveQuantity > 0)
}

async function printKitchenTicket(order) {
  printingOrder.value = order
  await nextTick()
  await printDocument(`キッチン伝票_${order.tableName}_${formatFileDateTime(order.orderedAt)}`)
  printingOrder.value = null
}

const orderCountText = computed(() => `本日の注文 ${orders.value.length}件（新しい順）`)

let unsubscribe = null

onMounted(() => {
  loadOrders()
  unsubscribe = subscribeAdminTopic({ onMessage: handleMessage, onConnect: loadOrders })
})

onBeforeUnmount(() => {
  unsubscribe?.()
})
</script>

<template>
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

  <div v-loading="loading">
    <el-text tag="p" type="info" style="margin-bottom: 12px">{{ orderCountText }}</el-text>
    <el-empty v-if="!loading && orders.length === 0" description="本日の注文はまだありません" />

    <el-space v-else direction="vertical" fill :size="12" style="width: 100%">
      <el-card v-for="order in orders" :key="order.orderId" shadow="never">
        <template #header>
          <div style="display: flex; align-items: center; justify-content: space-between">
            <el-space :size="12">
              <el-text tag="b" size="large">{{ order.tableName }}</el-text>
              <el-text>{{ formatTime(order.orderedAt) }}</el-text>
              <el-tag
                v-if="order.sessionStatus !== 'OPEN'"
                :type="SESSION_STATUSES[order.sessionStatus]?.tagType"
              >
                {{ SESSION_STATUSES[order.sessionStatus]?.label ?? order.sessionStatus }}
              </el-tag>
            </el-space>
            <el-button :disabled="!hasPrintItems(order)" @click="printKitchenTicket(order)">
              伝票印刷
            </el-button>
          </div>
        </template>

        <el-table :data="order.items" row-key="orderItemId" :show-header="false">
          <el-table-column>
            <template #default="{ row }">
              <el-text :type="row.effectiveQuantity === 0 ? 'info' : undefined">
                <del v-if="row.effectiveQuantity === 0">{{ row.dishName }}</del>
                <template v-else>{{ row.dishName }}</template>
              </el-text>
            </template>
          </el-table-column>
          <el-table-column width="200">
            <template #default="{ row }">
              <el-text :type="row.effectiveQuantity === 0 ? 'info' : undefined">
                × {{ row.effectiveQuantity === 0 ? row.quantity : row.effectiveQuantity }}
              </el-text>
              <el-text
                v-if="row.cancelledQuantity > 0 && row.effectiveQuantity > 0"
                type="info"
                size="small"
              >
                （{{ row.cancelledQuantity }}点取消）
              </el-text>
            </template>
          </el-table-column>
          <el-table-column width="100" align="right">
            <template #default="{ row }">
              <el-tag v-if="row.effectiveQuantity === 0" type="info">取消</el-tag>
              <el-button
                v-else-if="canCancel(order, row)"
                type="danger"
                link
                @click="openCancelDialog(order, row)"
              >
                取消
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </el-space>
  </div>

  <el-dialog
    v-model="cancelDialog.visible"
    title="注文を取り消しますか？"
    width="420px"
    :close-on-click-modal="!cancelDialog.submitting"
  >
    <template v-if="cancelDialog.item">
      <el-text tag="p" style="margin-bottom: 16px">
        {{ cancelDialog.order.tableName }} {{ cancelDialog.item.dishName }} ×
        {{ cancelDialog.item.effectiveQuantity }}
      </el-text>
      <el-form label-position="top" @submit.prevent="submitCancel">
        <el-form-item label="取り消す数量">
          <el-input-number
            v-model="cancelDialog.quantity"
            :min="1"
            :max="cancelDialog.item.effectiveQuantity"
            :disabled="cancelDialog.item.effectiveQuantity === 1"
            step-strictly
          />
        </el-form-item>
      </el-form>
      <el-text type="info" size="small"
        >取り消した商品はテーブルの合計金額から除外されます。</el-text
      >
    </template>
    <template #footer>
      <el-button :disabled="cancelDialog.submitting" @click="cancelDialog.visible = false">
        キャンセル
      </el-button>
      <el-button type="danger" :loading="cancelDialog.submitting" @click="submitCancel">
        取り消す
      </el-button>
    </template>
  </el-dialog>

  <KitchenTicket v-if="printingOrder" :order="printingOrder" />
</template>
