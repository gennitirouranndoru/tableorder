<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ApiError } from '../../api/http'
import { fetchTable } from '../../api/customerSession'
import { fetchOrderHistory } from '../../api/customerOrders'
import { useSharedCart } from '../../composables/useSharedCart'
import { useClosedRedirect } from '../../composables/useClosedRedirect'
import { formatMonthDayTime, formatYen } from '../../utils/format'
import CustomerTabbar from '../../components/customer/CustomerTabbar.vue'

// 注文履歴（SC-C-05、US-07）。現在の利用セッションの注文を注文時刻順に表示し、
// 取消を除いた税込合計を表示する。同じテーブルの他の端末の注文や、店舗側での取消もすぐに反映する
const route = useRoute()
const tableToken = route.params.tableToken
const { redirectIfClosed } = useClosedRedirect(tableToken)

// カートの点数（Tab のバッジ）用。同じ接続で注文確定・取消の通知も受け取る
const { sessionToken, cartError, itemCount } = useSharedCart(tableToken, {
  onConnect: reload,
  onMessage: (message) => {
    // 利用終了（SESSION_CLOSED）のときも取り直し、エラーの応答から利用終了画面へ移動する
    if (['ORDER_PLACED', 'ORDER_ITEM_CANCELLED', 'SESSION_CLOSED'].includes(message.type)) {
      reload()
    }
  },
})

const history = ref({ orders: [], totalAmount: 0, taxAmount: 0 })
const loading = ref(true)
// 取得に失敗したときの ApiError（利用終了 SESSION_CLOSED など）
const historyError = ref(null)
const error = computed(() => historyError.value ?? cartError.value)

// 通知が続けて届いたときに、古い取得結果で新しい結果を上書きしないようにする
let latestRequest = 0

async function reload() {
  const request = ++latestRequest
  try {
    const result = await fetchOrderHistory(sessionToken)
    if (request === latestRequest) {
      history.value = result
      historyError.value = null
    }
  } catch (e) {
    if (request === latestRequest && !redirectIfClosed(e)) {
      historyError.value = e instanceof ApiError ? e : new Error(String(e))
    }
  }
}

const tableName = ref('')
onMounted(async () => {
  fetchTable(tableToken)
    .then((table) => {
      tableName.value = table.tableName
    })
    .catch(() => {
      // テーブル名は表示だけに使うため、取得できなくても注文履歴は見られる
    })
  await reload()
  loading.value = false
})

const isEmpty = computed(() => history.value.orders.length === 0)

// 一部だけ取り消された明細は、残りの数量と取り消した数量を表示する（US-07 受け入れ条件 2）
function quantityText(item) {
  if (item.cancelledQuantity > 0 && item.effectiveQuantity > 0) {
    return `${formatYen(item.unitPrice)} × ${item.effectiveQuantity}（${item.cancelledQuantity}点取消）`
  }
  return `${formatYen(item.unitPrice)} × ${item.quantity}`
}
</script>

<template>
  <van-loading v-if="loading" class="orders-loading" vertical>読み込み中...</van-loading>
  <!-- 利用終了・無効な QR コードは利用終了・エラー画面（SC-C-07）へ移動する。それ以外のエラーはここに表示する -->
  <van-empty v-else-if="error" image="error" :description="error.message" />
  <div v-else class="orders">
    <header class="orders-header">
      <img class="store-mark" src="/mikazuki-mark.svg" alt="" />
      <div>
        <p class="store-name">三日月ハンバーガー</p>
        <p v-if="tableName" class="table-name">テーブル {{ tableName }}</p>
      </div>
    </header>

    <h1 class="orders-title">注文履歴</h1>
    <p class="price-note">価格は税込です。取消された商品は合計に含まれません。</p>

    <van-empty v-if="isEmpty" image="search" description="まだ注文がありません" />
    <section v-else aria-label="注文履歴">
      <article v-for="order in history.orders" :key="order.orderId" class="order-group">
        <h2 class="order-time">{{ formatMonthDayTime(order.orderedAt) }} の注文</h2>
        <ul class="order-lines">
          <li
            v-for="item in order.items"
            :key="item.orderItemId"
            class="order-line"
            :class="{ 'is-cancelled': item.effectiveQuantity === 0 }"
          >
            <div>
              <p class="order-line-name">{{ item.dishName }}</p>
              <p class="order-line-meta">{{ quantityText(item) }}</p>
            </div>
            <p class="order-line-amount">
              <van-tag v-if="item.effectiveQuantity === 0" type="danger">取消</van-tag>
              <template v-else>{{ formatYen(item.amount) }}</template>
            </p>
          </li>
        </ul>
      </article>
    </section>

    <div class="order-bar">
      <div class="total-row">
        <span>税込合計</span>
        <strong>{{ formatYen(history.totalAmount) }}</strong>
      </div>
      <p class="tax-row">（内消費税 {{ formatYen(history.taxAmount) }}）</p>
    </div>

    <CustomerTabbar :cart-count="itemCount" />
  </div>
</template>

<style scoped>
.orders {
  max-width: 430px;
  margin: 0 auto;
}

.orders-header {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 12px 16px;
}

.orders-header p {
  margin: 0;
}

.store-mark {
  width: 36px;
  height: 36px;
}

.table-name {
  font-size: 12px;
  color: var(--van-text-color-2);
}

.orders-title {
  margin: 4px 16px 0;
  font-size: 20px;
}

.price-note {
  margin: 4px 16px 8px;
  font-size: 12px;
  color: var(--van-text-color-2);
}

.order-group {
  padding: 0 16px;
}

.order-time {
  margin: 12px 0 0;
  font-size: 14px;
  color: var(--van-text-color-2);
}

.order-lines {
  margin: 0;
  padding: 0;
  list-style: none;
}

.order-line {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 0;
  border-bottom: 1px solid var(--van-border-color);
}

.order-line p {
  margin: 0;
}

.order-line-name {
  font-weight: bold;
}

.order-line.is-cancelled .order-line-name,
.order-line.is-cancelled .order-line-meta {
  color: var(--van-text-color-3);
  text-decoration: line-through;
}

.order-line-meta {
  margin-top: 4px;
  font-size: 12px;
  color: var(--van-text-color-2);
}

.order-line-amount {
  font-weight: bold;
  white-space: nowrap;
}

.order-bar {
  padding: 16px;
}

.total-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  font-size: 16px;
}

.total-row strong {
  font-size: 20px;
}

.tax-row {
  margin: 0;
  font-size: 12px;
  text-align: right;
  color: var(--van-text-color-2);
}

.orders-loading {
  padding-top: 40vh;
}
</style>
