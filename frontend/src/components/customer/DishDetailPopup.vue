<script setup>
import { ref, watch } from 'vue'
import { MAX_QUANTITY, MIN_QUANTITY } from '../../api/customerCart'
import { formatYen } from '../../utils/format'

// 商品詳細（SC-C-03、US-03 受け入れ条件 2・3）。画面の下から表示する。
// 売り切れの商品は「売り切れ」と表示し、数量選択と「カートに追加」を押せなくする。
// カートへの追加 API は呼び出し元（メニュー画面）が呼ぶ
const show = defineModel('show', { type: Boolean, default: false })

const props = defineProps({
  // 顧客向けメニューの商品（API 詳細仕様 2.2）
  dish: { type: Object, default: null },
  // 追加 API の送信中
  adding: { type: Boolean, default: false },
})

const emit = defineEmits(['add'])

const quantity = ref(MIN_QUANTITY)

// 開くたびに数量を 1 に戻す
watch(show, (value) => {
  if (value) {
    quantity.value = MIN_QUANTITY
  }
})

function add() {
  emit('add', { dish: props.dish, quantity: quantity.value })
}
</script>

<template>
  <van-popup v-model:show="show" position="bottom" round closeable>
    <div v-if="dish" class="dish-detail">
      <van-image
        class="dish-detail-image"
        :src="dish.imageUrl ?? undefined"
        width="100%"
        height="200"
        fit="cover"
        radius="8"
        :alt="dish.name"
      />
      <h2 class="dish-detail-name">{{ dish.name }}</h2>
      <p class="dish-detail-price">{{ formatYen(dish.price) }}（税込）</p>
      <p v-if="dish.description" class="dish-detail-description">{{ dish.description }}</p>

      <van-tag v-if="dish.soldOut" type="danger" size="large">売り切れ</van-tag>
      <div v-else class="dish-detail-quantity">
        <span>数量</span>
        <van-stepper
          v-model="quantity"
          :min="MIN_QUANTITY"
          :max="MAX_QUANTITY"
          integer
          input-width="40px"
          button-size="32px"
        />
      </div>

      <van-button
        class="dish-detail-add"
        type="primary"
        block
        round
        :disabled="dish.soldOut"
        :loading="adding"
        loading-text="追加しています..."
        @click="add"
      >
        カートに追加
      </van-button>
    </div>
  </van-popup>
</template>

<style scoped>
.dish-detail {
  max-width: 430px;
  margin: 0 auto;
  padding: 16px;
}

.dish-detail-name {
  margin: 12px 0 4px;
  font-size: 18px;
}

.dish-detail-price {
  margin: 0 0 8px;
  font-weight: bold;
}

.dish-detail-description {
  margin: 0 0 12px;
  color: var(--van-text-color-2);
  white-space: pre-wrap;
}

.dish-detail-quantity {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 4px;
}

.dish-detail-add {
  margin-top: 16px;
}
</style>
