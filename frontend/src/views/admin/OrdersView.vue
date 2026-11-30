<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { fetchOrders } from '../../api/adminOrders'
import { ApiError } from '../../api/http'
import CancelOrderItemDialog from '../../components/admin/CancelOrderItemDialog.vue'
import KitchenTicket from '../../components/admin/KitchenTicket.vue'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { adminTopicStatus, subscribeAdminTopic } from '../../realtime/adminTopic'
import {
  addDaysToDateText,
  formatDateWithWeekday,
  formatFileDateTime,
  formatTime,
  todayDateText,
} from '../../utils/format'
import { SESSION_STATUSES } from '../../utils/labels'
import { printDocument } from '../../utils/print'

// 注文一覧（SC-S-03）。選んだ日の注文を新しい順に表示する（US-13）。
// 初期表示は今日。今日を含む直近 7 日間から選べる。
// 注文明細の取消（US-14）とキッチン伝票の出力（US-25、印刷または PDF 保存）を行う。
// 新しい注文の通知と通知音は共通レイアウトが出す

const handleLoginExpired = useAdminLoginExpired()

const orders = ref([])
const loading = ref(true)
const loadError = ref('')

// ---- 表示する日付（API 詳細仕様 5.6） ----

const ORDER_LIST_DAYS = 7

const selectedDate = ref(todayDateText())

// 画面を開いたまま日付が変わっても直近 7 日間になるよう、選択肢は開くたびに作り直す
const dateOptions = ref([])

function refreshDateOptions() {
  const today = todayDateText()
  dateOptions.value = Array.from({ length: ORDER_LIST_DAYS }, (_, index) => {
    const date = addDaysToDateText(today, -index)
    const prefix = index === 0 ? '今日 ' : index === 1 ? '昨日 ' : ''
    return { value: date, label: `${prefix}${formatDateWithWeekday(date)}` }
  })
}

refreshDateOptions()

const isToday = computed(() => selectedDate.value === todayDateText())

function changeDate() {
  orders.value = []
  loading.value = true
  loadOrders()
}

// 古いリクエストの結果で新しい結果を上書きしないための番号
let loadSequence = 0

async function loadOrders() {
  const sequence = ++loadSequence
  try {
    const data = await fetchOrders(selectedDate.value)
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

// 新しい注文は今日の一覧にだけ追加する。過去の日付の表示中は追加しない（通知音は共通レイアウトが鳴らす）
function addOrder(order) {
  if (!isToday.value) {
    return
  }
  if (orders.value.some((existing) => existing.orderId === order.orderId)) {
    return
  }
  orders.value = [order, ...orders.value]
}

// 会計・強制クローズ・再開で利用セッションの状態が変わったら、注文の状態表示を取り直す。
// changedTable.sessionId はそのテーブルで OPEN の利用セッション（空席は null）
// 表示中の状態（OPEN かどうか）と、そのセッションが今 OPEN かどうかが食い違う注文があれば、表示が古い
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
})

function openCancelDialog(order, item) {
  cancelDialog.order = order
  cancelDialog.item = item
  cancelDialog.visible = true
}

// 取消後の数量・金額を、表示中の明細に反映する
function applyCancelled(data) {
  const { item } = cancelDialog
  item.cancelledQuantity = data.cancelledQuantity
  item.effectiveQuantity = data.effectiveQuantity
  item.amount = data.amount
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

const orderCountText = computed(() => `注文 ${orders.value.length}件（新しい順）`)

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
    <el-space :size="12" style="margin-bottom: 12px">
      <el-select
        v-model="selectedDate"
        style="width: 160px"
        @visible-change="(visible) => visible && refreshDateOptions()"
        @change="changeDate"
      >
        <el-option
          v-for="option in dateOptions"
          :key="option.value"
          :label="option.label"
          :value="option.value"
        />
      </el-select>
      <el-text type="info">{{ orderCountText }}</el-text>
    </el-space>
    <el-empty
      v-if="!loading && orders.length === 0"
      :description="isToday ? '本日の注文はまだありません' : 'この日の注文はありません'"
    />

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

  <CancelOrderItemDialog
    v-model="cancelDialog.visible"
    :table-name="cancelDialog.order?.tableName"
    :item="cancelDialog.item"
    @cancelled="applyCancelled"
    @stale="loadOrders"
  />

  <KitchenTicket v-if="printingOrder" :order="printingOrder" />
</template>
