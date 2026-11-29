<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import {
  deleteCategory,
  deleteDish,
  fetchCategories,
  fetchDishes,
  updateCategorySortOrder,
  updateDishSoldOut,
  updateDishVisibility,
} from '../../api/adminMenu'
import { ApiError } from '../../api/http'
import CategoryNameDialog from '../../components/admin/CategoryNameDialog.vue'
import DishFormDialog from '../../components/admin/DishFormDialog.vue'
import { useAdminLoginExpired } from '../../composables/useAdminLoginExpired'
import { formatYen } from '../../utils/format'

// メニュー管理（SC-S-05）。カテゴリの追加・名前変更・削除・並べ替え（US-19）と、
// 商品の追加・編集・削除、表示／非表示と売り切れの切り替え（US-20、US-21）を行う。
// 商品は全件を取得し、選んだカテゴリでの絞り込みは画面側で行う

const handleLoginExpired = useAdminLoginExpired()

const categories = ref([])
const dishes = ref([])
const loading = ref(true)
const loadError = ref('')

// 絞り込むカテゴリ。null はすべてのカテゴリ
const selectedCategoryId = ref(null)

const visibleDishes = computed(() =>
  selectedCategoryId.value === null
    ? dishes.value
    : dishes.value.filter((dish) => dish.categoryId === selectedCategoryId.value),
)

// 古いリクエストの結果で新しい結果を上書きしないための番号
let loadSequence = 0

async function loadMenu() {
  const sequence = ++loadSequence
  try {
    const [categoryData, dishData] = await Promise.all([fetchCategories(), fetchDishes()])
    if (sequence !== loadSequence) {
      return
    }
    categories.value = categoryData.categories
    dishes.value = dishData.dishes
    loadError.value = ''
    // 選んでいたカテゴリが削除されていたら、すべてのカテゴリに戻す
    if (!categories.value.some((category) => category.categoryId === selectedCategoryId.value)) {
      selectedCategoryId.value = null
    }
  } catch (error) {
    if (sequence !== loadSequence) {
      return
    }
    if (!(await handleError(error))) {
      loadError.value = error instanceof ApiError ? error.message : String(error)
    }
  } finally {
    if (sequence === loadSequence) {
      loading.value = false
    }
  }
}

// ログイン期限切れならログイン画面へ移動して true を返す。それ以外は false
async function handleError(error) {
  if (error instanceof ApiError && error.code === 'UNAUTHORIZED') {
    await handleLoginExpired()
    return true
  }
  return false
}

// 一覧の操作が失敗したときの共通処理。エラーを表示し、画面の内容が古ければ取り直す
async function handleActionError(error) {
  if (await handleError(error)) {
    return
  }
  ElMessage.error(error instanceof ApiError ? error.message : String(error))
  if (
    error instanceof ApiError &&
    ['NOT_FOUND', 'VALIDATION_ERROR', 'CATEGORY_HAS_DISHES'].includes(error.code)
  ) {
    loadMenu()
  }
}

onMounted(loadMenu)

// ---- カテゴリ ----

const categoryDialogVisible = ref(false)
// 名前を変えるカテゴリ。追加のときは null
const editingCategory = ref(null)

function openAddCategory() {
  editingCategory.value = null
  categoryDialogVisible.value = true
}

function openRenameCategory(category) {
  editingCategory.value = category
  categoryDialogVisible.value = true
}

const sorting = ref(false)

// 上下に 1 つ動かした並び順を送る。サーバーは全カテゴリの ID を受け取る（API 詳細仕様 5.16）
async function moveCategory(index, offset) {
  if (sorting.value) {
    return
  }
  const ids = categories.value.map((category) => category.categoryId)
  const target = index + offset
  ;[ids[index], ids[target]] = [ids[target], ids[index]]
  sorting.value = true
  try {
    const data = await updateCategorySortOrder(ids)
    categories.value = data.categories
    // 全カテゴリ表示のとき商品の並びもカテゴリ順になるよう、商品も取り直す
    dishes.value = (await fetchDishes()).dishes
  } catch (error) {
    await handleActionError(error)
  } finally {
    sorting.value = false
  }
}

// 商品が残るカテゴリは削除できないため、理由を表示する（US-19 受け入れ条件 3）。
// 判定はサーバーでも行い、画面が古かった場合はサーバーの理由を表示する
async function confirmDeleteCategory(category) {
  if (category.dishCount > 0) {
    await ElMessageBox.alert(
      `商品が ${category.dishCount} 件登録されています。商品を別のカテゴリに移すか削除してから、もう一度お試しください。`,
      `「${category.name}」は削除できません`,
      { confirmButtonText: '閉じる', type: 'warning' },
    ).catch(() => {})
    return
  }
  try {
    await ElMessageBox.confirm(
      '削除すると元に戻せません。',
      `「${category.name}」を削除しますか？`,
      {
        confirmButtonText: '削除する',
        cancelButtonText: 'キャンセル',
        confirmButtonType: 'danger',
        type: 'warning',
      },
    )
  } catch {
    return
  }
  try {
    await deleteCategory(category.categoryId)
    ElMessage.success('カテゴリを削除しました')
    loadMenu()
  } catch (error) {
    await handleActionError(error)
  }
}

// ---- 商品 ----

const dishDialogVisible = ref(false)
// 編集する商品。追加のときは null
const editingDish = ref(null)

function openAddDish() {
  editingDish.value = null
  dishDialogVisible.value = true
}

function openEditDish(dish) {
  editingDish.value = dish
  dishDialogVisible.value = true
}

// 切り替え中の商品。同じ商品を続けて押しても二重に送らない
const togglingDishIds = ref(new Set())

// 表示／非表示、売り切れを 1 クリックで切り替える（US-20 受け入れ条件 4、US-21）。
// スイッチは成功してから切り替わる
async function toggleDish(dish, field, value) {
  if (togglingDishIds.value.has(dish.dishId)) {
    return
  }
  togglingDishIds.value.add(dish.dishId)
  try {
    if (field === 'visible') {
      dish.visible = (await updateDishVisibility(dish.dishId, value)).visible
    } else {
      dish.soldOut = (await updateDishSoldOut(dish.dishId, value)).soldOut
    }
  } catch (error) {
    await handleActionError(error)
  } finally {
    togglingDishIds.value.delete(dish.dishId)
  }
}

async function confirmDeleteDish(dish) {
  try {
    await ElMessageBox.confirm(
      '顧客側のメニューから消えます。過去の注文履歴と売上統計には商品名が残ります。',
      `「${dish.name}」を削除しますか？`,
      {
        confirmButtonText: '削除する',
        cancelButtonText: 'キャンセル',
        confirmButtonType: 'danger',
        type: 'warning',
      },
    )
  } catch {
    return
  }
  try {
    await deleteDish(dish.dishId)
    ElMessage.success('商品を削除しました')
    loadMenu()
  } catch (error) {
    await handleActionError(error)
  }
}
</script>

<template>
  <el-alert
    v-if="loadError"
    :title="loadError"
    type="error"
    show-icon
    :closable="false"
    style="margin-bottom: 16px"
  >
    <el-button size="small" @click="loadMenu">再読み込み</el-button>
  </el-alert>

  <el-row :gutter="16">
    <el-col :span="7">
      <el-card v-loading="loading" shadow="never">
        <template #header>
          <div style="display: flex; align-items: center; justify-content: space-between">
            <el-text tag="b">カテゴリ</el-text>
            <el-button size="small" @click="openAddCategory">＋ 追加</el-button>
          </div>
        </template>
        <el-text tag="p" type="info" size="small" style="margin-bottom: 8px">
          上から順に、顧客側のメニューのタブに表示されます。
        </el-text>
        <el-menu :default-active="String(selectedCategoryId)" style="border-right: none">
          <el-menu-item index="null" @click="selectedCategoryId = null">
            すべてのカテゴリ（{{ dishes.length }}品）
          </el-menu-item>
          <el-menu-item
            v-for="(category, index) in categories"
            :key="category.categoryId"
            :index="String(category.categoryId)"
            style="justify-content: space-between"
            @click="selectedCategoryId = category.categoryId"
          >
            <span>{{ category.name }}（{{ category.dishCount }}品）</span>
            <span @click.stop>
              <el-button
                link
                aria-label="上へ移動"
                :disabled="index === 0 || sorting"
                @click="moveCategory(index, -1)"
                >↑</el-button
              >
              <el-button
                link
                aria-label="下へ移動"
                :disabled="index === categories.length - 1 || sorting"
                @click="moveCategory(index, 1)"
                >↓</el-button
              >
              <el-button link type="primary" @click="openRenameCategory(category)"
                >名前変更</el-button
              >
              <el-button link type="danger" @click="confirmDeleteCategory(category)"
                >削除</el-button
              >
            </span>
          </el-menu-item>
        </el-menu>
        <el-empty
          v-if="!loading && categories.length === 0"
          description="カテゴリがありません"
          :image-size="60"
        />
      </el-card>
    </el-col>

    <el-col :span="17">
      <el-card v-loading="loading" shadow="never">
        <template #header>
          <div style="display: flex; align-items: center; justify-content: space-between">
            <el-text tag="b">商品</el-text>
            <el-space>
              <!-- null を「すべてのカテゴリ」の値として扱うため、空とみなす値から外す -->
              <el-select
                v-model="selectedCategoryId"
                :empty-values="[undefined]"
                aria-label="カテゴリで絞り込む"
                style="width: 200px"
              >
                <el-option label="すべてのカテゴリ" :value="null" />
                <el-option
                  v-for="category in categories"
                  :key="category.categoryId"
                  :label="category.name"
                  :value="category.categoryId"
                />
              </el-select>
              <el-button type="primary" :disabled="categories.length === 0" @click="openAddDish">
                ＋ 商品を追加
              </el-button>
            </el-space>
          </div>
        </template>
        <el-text tag="p" type="info" size="small" style="margin-bottom: 8px">
          価格は税込です。「表示」「売り切れ」は 1
          クリックで切り替わり、顧客側のメニューに反映されます。
        </el-text>
        <el-table :data="visibleDishes" row-key="dishId" empty-text="商品がありません">
          <el-table-column prop="sortOrder" label="表示順" width="80" />
          <el-table-column label="画像" width="80">
            <template #default="{ row }">
              <el-image
                v-if="row.imageUrl"
                :src="row.imageUrl"
                fit="cover"
                style="width: 48px; height: 48px"
              />
            </template>
          </el-table-column>
          <el-table-column label="商品名" min-width="220">
            <template #default="{ row }">
              <el-text tag="b">{{ row.name }}</el-text>
              <el-text v-if="selectedCategoryId === null" type="info" size="small">
                （{{ row.categoryName }}）
              </el-text>
              <el-text v-if="row.description" tag="p" type="info" size="small" truncated>
                {{ row.description }}
              </el-text>
            </template>
          </el-table-column>
          <el-table-column label="価格" width="100" align="right">
            <template #default="{ row }">{{ formatYen(row.price) }}</template>
          </el-table-column>
          <el-table-column label="表示" width="100" align="center">
            <template #default="{ row }">
              <el-switch
                :model-value="row.visible"
                :loading="togglingDishIds.has(row.dishId)"
                inline-prompt
                active-text="表示"
                inactive-text="非表示"
                :aria-label="`${row.name}を顧客側に表示する`"
                @change="(value) => toggleDish(row, 'visible', value)"
              />
            </template>
          </el-table-column>
          <el-table-column label="売り切れ" width="100" align="center">
            <template #default="{ row }">
              <el-switch
                :model-value="row.soldOut"
                :loading="togglingDishIds.has(row.dishId)"
                inline-prompt
                active-text="売切"
                inactive-text="販売中"
                style="--el-switch-on-color: var(--el-color-danger)"
                :aria-label="`${row.name}を売り切れにする`"
                @change="(value) => toggleDish(row, 'soldOut', value)"
              />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="center">
            <template #default="{ row }">
              <el-button link type="primary" @click="openEditDish(row)">編集</el-button>
              <el-button link type="danger" @click="confirmDeleteDish(row)">削除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </el-col>
  </el-row>

  <CategoryNameDialog
    v-model="categoryDialogVisible"
    :category="editingCategory"
    @saved="loadMenu"
    @stale="loadMenu"
  />
  <DishFormDialog
    v-model="dishDialogVisible"
    :dish="editingDish"
    :categories="categories"
    :default-category-id="selectedCategoryId"
    @saved="loadMenu"
    @stale="loadMenu"
  />
</template>
