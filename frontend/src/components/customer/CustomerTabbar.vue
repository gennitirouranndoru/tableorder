<script setup>
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { loadSessionToken } from '../../utils/sessionToken'
import StaffCallPopup from './StaffCallPopup.vue'

// 顧客側の画面下部のナビゲーション。カートには商品の点数を表示する。
// 「呼び出し」は画面を移動せず、呼び出し（SC-C-06）を開く
defineProps({
  // カートの商品の点数（数量の合計）。0 なら表示しない
  cartCount: { type: Number, default: 0 },
})

const route = useRoute()
const tableToken = route.params.tableToken
const sessionToken = loadSessionToken(tableToken) ?? ''

const callShown = ref(false)
</script>

<template>
  <van-tabbar route placeholder>
    <van-tabbar-item icon="shop-o" :to="{ name: 'customer-menu', params: { tableToken } }">
      メニュー
    </van-tabbar-item>
    <van-tabbar-item
      icon="cart-o"
      :badge="cartCount > 0 ? cartCount : ''"
      :to="{ name: 'customer-cart', params: { tableToken } }"
    >
      カート
    </van-tabbar-item>
    <van-tabbar-item icon="orders-o" :to="{ name: 'customer-orders', params: { tableToken } }">
      注文履歴
    </van-tabbar-item>
    <van-tabbar-item class="call-tab" icon="service-o" @click="callShown = true">
      呼び出し
    </van-tabbar-item>
  </van-tabbar>
  <StaffCallPopup v-model:show="callShown" :session-token="sessionToken" />
</template>

<style scoped>
.call-tab {
  color: var(--van-danger-color);
}
</style>
