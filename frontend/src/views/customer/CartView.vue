<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { showDialog, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import { ApiError } from '../../api/http'
import { fetchTable } from '../../api/customerSession'
import { MAX_QUANTITY, MIN_QUANTITY, removeCartItem, updateCartItem } from '../../api/customerCart'
import { placeOrder } from '../../api/customerOrders'
import { useSharedCart } from '../../composables/useSharedCart'
import { useClosedRedirect } from '../../composables/useClosedRedirect'
import { formatYen } from '../../utils/format'
import CustomerTabbar from '../../components/customer/CustomerTabbar.vue'

// カート（SC-C-04、US-04、US-05）。同じテーブルの全端末で 1 つのカートを共有し、
// 他の端末での変更もすぐに反映する。「注文する」で確認ダイアログを開き、注文を確定する
const route = useRoute()
const tableToken = route.params.tableToken
const { redirectIfClosed } = useClosedRedirect(tableToken)

const { sessionToken, cart, loading, cartError, itemCount, setCart, reload } =
  useSharedCart(tableToken)

const tableName = ref('')
onMounted(async () => {
  try {
    tableName.value = (await fetchTable(tableToken)).tableName
  } catch {
    // テーブル名は表示だけに使うため、取得できなくてもカートは使える
  }
})

const isEmpty = computed(() => cart.value.items.length === 0)

// 売り切れ・非表示・削除済みの商品は、注文確定時に拒否される（US-05 受け入れ条件 4）
function unavailableLabel(item) {
  if (item.visible && !item.deleted && item.soldOut) {
    return '売り切れ'
  }
  if (!item.visible || item.deleted) {
    return 'ご注文いただけません'
  }
  return ''
}

// 数量の変更・削除の送信中の商品。送信中はその商品のボタンを押せなくする
const updatingDishIds = ref(new Set())

// 成功したら true を返す
async function runCartUpdate(dishId, request) {
  updatingDishIds.value.add(dishId)
  try {
    setCart(await request())
    return true
  } catch (error) {
    if (redirectIfClosed(error)) {
      return false
    }
    showToast(errorText(error))
    // 他の端末で削除された場合などは、最新のカートに合わせる
    await reload()
    return false
  } finally {
    updatingDishIds.value.delete(dishId)
  }
}

// 数量の表示は、サーバーが変更を受け付けてから切り替える（失敗したら元の数量のまま）。
// 入力欄は 1 文字ごとに送信されて 2 桁を入力できないため、直接入力させず「－」「＋」だけで変える
function changeQuantity(item, quantity) {
  const value = Number(quantity)
  if (value === item.quantity) {
    return true
  }
  return runCartUpdate(item.dishId, () => updateCartItem(sessionToken, item.dishId, value))
}

function removeItem(item) {
  runCartUpdate(item.dishId, () => removeCartItem(sessionToken, item.dishId))
}

// 注文内容の確認（US-05 受け入れ条件 1）
const confirmShown = ref(false)
const placing = ref(false)

function openConfirm() {
  if (isEmpty.value) {
    return
  }
  confirmShown.value = true
}

async function confirmOrder() {
  placing.value = true
  try {
    await placeOrder(sessionToken)
    // 他の端末には WebSocket の CART_UPDATED で空のカートが届く
    setCart({ items: [], totalAmount: 0, taxAmount: 0 })
    confirmShown.value = false
    showDialog({
      title: 'ご注文を承りました',
      message: '料理ができあがるまで、少々お待ちください。',
    })
  } catch (error) {
    confirmShown.value = false
    if (redirectIfClosed(error)) {
      return
    }
    await reload()
    if (error instanceof ApiError && error.code === 'DISH_UNAVAILABLE') {
      // どの商品が注文できないかを表示する（US-05 受け入れ条件 4）
      const names = (error.data?.dishes ?? []).map((dish) => `・${dish.dishName}`).join('\n')
      showDialog({
        title: 'ご注文いただけない商品があります',
        message: `${names}\n\n売り切れなどのため、カートから削除してから注文してください。`,
        messageAlign: 'left',
      })
      return
    }
    // CART_EMPTY は、同じテーブルの別の端末が先に注文を確定した場合など
    showToast(errorText(error))
  } finally {
    placing.value = false
  }
}

function errorText(error) {
  return error instanceof ApiError ? error.message : String(error)
}
</script>

<template>
  <van-loading v-if="loading" class="cart-loading" vertical>読み込み中...</van-loading>
  <!-- 利用終了・無効な QR コードは利用終了・エラー画面（SC-C-07）へ移動する。それ以外のエラーはここに表示する -->
  <van-empty v-else-if="cartError" image="error" :description="cartError.message" />
  <div v-else class="cart">
    <header class="cart-header">
      <img class="store-mark" src="/mikazuki-mark.svg" alt="" />
      <div>
        <p class="store-name">三日月ハンバーガー</p>
        <p v-if="tableName" class="table-name">テーブル {{ tableName }}</p>
      </div>
    </header>

    <h1 class="cart-title">カート</h1>
    <p class="price-note">価格は税込です。</p>

    <van-empty v-if="isEmpty" image="search" description="カートに商品がありません" />
    <ul v-else class="cart-list">
      <li
        v-for="item in cart.items"
        :key="item.dishId"
        class="cart-item"
        :class="{ 'is-unavailable': unavailableLabel(item) }"
      >
        <van-image
          :src="item.imageUrl ?? undefined"
          width="64"
          height="64"
          fit="cover"
          radius="8"
          :alt="item.dishName"
        />
        <div class="cart-item-body">
          <p class="cart-item-name">{{ item.dishName }}</p>
          <van-tag v-if="unavailableLabel(item)" type="danger">{{
            unavailableLabel(item)
          }}</van-tag>
          <p class="cart-item-unit">{{ formatYen(item.price) }} × {{ item.quantity }}</p>
          <div class="cart-item-actions">
            <van-stepper
              :model-value="item.quantity"
              :min="MIN_QUANTITY"
              :max="MAX_QUANTITY"
              integer
              disable-input
              input-width="36px"
              button-size="28px"
              :disabled="updatingDishIds.has(item.dishId)"
              :before-change="(value) => changeQuantity(item, value)"
            />
            <van-button
              size="small"
              plain
              :disabled="updatingDishIds.has(item.dishId)"
              @click="removeItem(item)"
            >
              削除
            </van-button>
          </div>
        </div>
        <p class="cart-item-subtotal">
          <span class="subtotal-label">小計</span>
          {{ formatYen(item.subtotal) }}
        </p>
      </li>
    </ul>

    <div class="order-bar">
      <div class="total-row">
        <span>税込合計</span>
        <strong>{{ formatYen(cart.totalAmount) }}</strong>
      </div>
      <p class="tax-row">（内消費税 {{ formatYen(cart.taxAmount) }}）</p>
      <van-button type="primary" block round :disabled="isEmpty" @click="openConfirm">
        注文する
      </van-button>
    </div>

    <van-popup
      v-model:show="confirmShown"
      position="bottom"
      round
      :close-on-click-overlay="!placing"
    >
      <div class="confirm">
        <h2 class="confirm-title">注文内容の確認</h2>
        <ul class="confirm-list">
          <li v-for="item in cart.items" :key="item.dishId">
            <span>{{ item.dishName }} × {{ item.quantity }}</span>
            <span>{{ formatYen(item.subtotal) }}</span>
          </li>
        </ul>
        <div class="total-row">
          <span>税込合計</span>
          <strong>{{ formatYen(cart.totalAmount) }}</strong>
        </div>
        <div class="confirm-actions">
          <van-button
            type="primary"
            block
            round
            :loading="placing"
            :disabled="isEmpty"
            loading-text="送信中..."
            @click="confirmOrder"
          >
            注文を確定する
          </van-button>
          <van-button block round :disabled="placing" @click="confirmShown = false">
            閉じる
          </van-button>
        </div>
      </div>
    </van-popup>

    <CustomerTabbar :cart-count="itemCount" />
  </div>
</template>

<style scoped>
.cart {
  max-width: 430px;
  margin: 0 auto;
}

.cart-header {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 12px 16px;
}

.cart-header p {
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

.cart-title {
  margin: 4px 16px 0;
  font-size: 20px;
}

.price-note {
  margin: 4px 16px 8px;
  font-size: 12px;
  color: var(--van-text-color-2);
}

.cart-list {
  margin: 0;
  padding: 0 16px;
  list-style: none;
}

.cart-item {
  display: grid;
  grid-template-columns: 64px 1fr auto;
  gap: 12px;
  padding: 12px 0;
  border-bottom: 1px solid var(--van-border-color);
}

.cart-item.is-unavailable .cart-item-name {
  color: var(--van-text-color-2);
}

.cart-item-name {
  margin: 0 0 4px;
  font-weight: bold;
}

.cart-item-unit {
  margin: 4px 0 8px;
  font-size: 12px;
  color: var(--van-text-color-2);
}

.cart-item-actions {
  display: flex;
  gap: 8px;
  align-items: center;
}

.cart-item-subtotal {
  margin: 0;
  font-weight: bold;
  text-align: right;
  white-space: nowrap;
}

.subtotal-label {
  display: block;
  font-size: 12px;
  font-weight: normal;
  color: var(--van-text-color-2);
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
  margin: 0 0 12px;
  font-size: 12px;
  text-align: right;
  color: var(--van-text-color-2);
}

.confirm {
  padding: 20px 16px;
}

.confirm-title {
  margin: 0 0 12px;
  font-size: 18px;
}

.confirm-list {
  margin: 0 0 12px;
  padding: 0;
  list-style: none;
}

.confirm-list li {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 0;
  border-bottom: 1px solid var(--van-border-color);
}

.confirm-actions {
  display: grid;
  gap: 8px;
  margin-top: 16px;
}

.cart-loading {
  padding-top: 40vh;
}
</style>
