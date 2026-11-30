<script setup>
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { showToast } from 'vant'
import 'vant/es/toast/style'
import { ApiError } from '../../api/http'
import { fetchTable } from '../../api/customerSession'
import { fetchMenu } from '../../api/customerMenu'
import { addCartItem } from '../../api/customerCart'
import { useSharedCart } from '../../composables/useSharedCart'
import { useClosedRedirect } from '../../composables/useClosedRedirect'
import { formatYen } from '../../utils/format'
import DishDetailPopup from '../../components/customer/DishDetailPopup.vue'
import CustomerTabbar from '../../components/customer/CustomerTabbar.vue'

// メニュー（SC-C-02、US-03）。カテゴリのタブは店舗側で設定した順に並べ、
// 非表示の商品と、表示できる商品が無いカテゴリはサーバーが返さない（API 詳細仕様 4.4）。
// 商品をタップすると商品詳細（SC-C-03）を開き、カートに追加できる
const route = useRoute()
const tableToken = route.params.tableToken
const { redirectIfClosed } = useClosedRedirect(tableToken)

const loading = ref(true)
const errorMessage = ref('')
const tableName = ref('')
const categories = ref([])
const activeCategoryId = ref(null)

// 画面下部のカートの点数。他の端末での追加も反映する（US-04）。
// 会計済みの端末では、カートの取得が SESSION_CLOSED になり利用終了画面へ移動する（US-09）
const { sessionToken, itemCount, setCart } = useSharedCart(tableToken)

onMounted(async () => {
  try {
    const [table, menu] = await Promise.all([fetchTable(tableToken), fetchMenu()])
    tableName.value = table.tableName
    categories.value = menu.categories
    activeCategoryId.value = menu.categories[0]?.categoryId ?? null
  } catch (error) {
    if (!redirectIfClosed(error)) {
      errorMessage.value = error instanceof ApiError ? error.message : String(error)
    }
  } finally {
    loading.value = false
  }
})

// 商品詳細（SC-C-03）
const detailShown = ref(false)
const selectedDish = ref(null)
const adding = ref(false)

function openDetail(dish) {
  selectedDish.value = dish
  detailShown.value = true
}

async function addToCart({ dish, quantity }) {
  adding.value = true
  try {
    setCart(await addCartItem(sessionToken, dish.dishId, quantity))
    detailShown.value = false
    showToast('カートに追加しました')
  } catch (error) {
    if (!(error instanceof ApiError)) {
      showToast(String(error))
      return
    }
    if (redirectIfClosed(error)) {
      return
    }
    // 開いた後に店舗側で売り切れにされた場合は、メニューと詳細の表示も売り切れにする
    if (error.code === 'DISH_UNAVAILABLE' && error.data?.dishes?.[0]?.soldOut) {
      dish.soldOut = true
    }
    // 数量の上限を超えた場合などは、項目ごとの説明（カートにある数量を含む）を出す
    showToast(error.data?.fields?.[0]?.message ?? error.message)
  } finally {
    adding.value = false
  }
}
</script>

<template>
  <van-loading v-if="loading" class="menu-loading" vertical>読み込み中...</van-loading>
  <!-- 利用終了・無効な QR コードは利用終了・エラー画面（SC-C-07）へ移動する。それ以外のエラーはここに表示する -->
  <van-empty v-else-if="errorMessage" image="error" :description="errorMessage" />
  <div v-else class="menu">
    <header class="menu-header">
      <img class="store-mark" src="/mikazuki-mark.svg" alt="" />
      <div>
        <p class="store-name">三日月ハンバーガー</p>
        <p class="table-name">テーブル {{ tableName }}</p>
      </div>
    </header>

    <van-empty v-if="categories.length === 0" description="現在ご注文いただける商品はありません" />
    <van-tabs v-else v-model:active="activeCategoryId" sticky>
      <van-tab
        v-for="category in categories"
        :key="category.categoryId"
        :name="category.categoryId"
        :title="category.name"
      >
        <p class="price-note">価格は税込です。</p>
        <ul class="dish-list">
          <li
            v-for="dish in category.dishes"
            :key="dish.dishId"
            class="dish-card"
            :class="{ 'is-sold-out': dish.soldOut }"
            @click="openDetail(dish)"
          >
            <van-image
              class="dish-image"
              :src="dish.imageUrl ?? undefined"
              width="72"
              height="72"
              fit="cover"
              radius="8"
              :alt="dish.name"
            />
            <div class="dish-body">
              <p class="dish-name">{{ dish.name }}</p>
              <van-tag v-if="dish.soldOut" type="danger">売り切れ</van-tag>
            </div>
            <p class="dish-price">{{ formatYen(dish.price) }}</p>
          </li>
        </ul>
      </van-tab>
    </van-tabs>

    <DishDetailPopup
      v-model:show="detailShown"
      :dish="selectedDish"
      :adding="adding"
      @add="addToCart"
    />

    <CustomerTabbar :cart-count="itemCount" />
  </div>
</template>

<style scoped>
.menu {
  max-width: 430px;
  margin: 0 auto;
}

.menu-header {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 12px 16px;
}

.menu-header p {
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

.price-note {
  margin: 8px 16px;
  font-size: 12px;
  color: var(--van-text-color-2);
}

.dish-list {
  margin: 0;
  padding: 0 16px 16px;
  list-style: none;
}

.dish-card {
  display: grid;
  grid-template-columns: 72px 1fr auto;
  gap: 12px;
  align-items: center;
  padding: 10px 0;
  border-bottom: 1px solid var(--van-border-color);
  cursor: pointer;
}

.dish-card.is-sold-out {
  opacity: 0.6;
}

.dish-name {
  margin: 0 0 4px;
  font-weight: bold;
}

.dish-price {
  margin: 0;
  font-weight: bold;
}

.menu-loading {
  padding-top: 40vh;
}
</style>
