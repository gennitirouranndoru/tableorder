import http from './http'

// メニュー管理の API（API 詳細仕様 5.12〜5.22）

// ---- カテゴリ ----

// data は { categories: [{ categoryId, name, sortOrder, dishCount }] }。表示順に並ぶ（5.12）
export function fetchCategories() {
  return http.get('/admin/categories')
}

// data は追加したカテゴリ。一覧の最後に並ぶ（5.13）
export function addCategory(name) {
  return http.post('/admin/categories', { name })
}

// data は更新したカテゴリ。表示順は変わらない（5.14）
export function updateCategory(categoryId, name) {
  return http.put(`/admin/categories/${categoryId}`, { name })
}

// 商品が紐づくカテゴリは CATEGORY_HAS_DISHES になる（5.15）
export function deleteCategory(categoryId) {
  return http.delete(`/admin/categories/${categoryId}`)
}

// categoryIds は全カテゴリの ID を表示したい順に並べた配列。data は 5.12 と同じ（5.16）
export function updateCategorySortOrder(categoryIds) {
  return http.put('/admin/categories/sort-order', { categoryIds })
}

// ---- 商品 ----

// data は { dishes: [商品（2.8）] }。categoryId を省略すると全カテゴリ（5.17）
export function fetchDishes(categoryId) {
  return http.get('/admin/dishes', { params: { categoryId } })
}

// dish は { categoryId, name, price, description, imageUrl, sortOrder, visible }。
// sortOrder を null にするとそのカテゴリの最後に並ぶ。data は追加した商品（5.18）
export function addDish(dish) {
  return http.post('/admin/dishes', dish)
}

// dish は { categoryId, name, price, description, imageUrl, sortOrder }。
// 表示／非表示と売り切れは変わらない。data は更新した商品（5.19）
export function updateDish(dishId, dish) {
  return http.put(`/admin/dishes/${dishId}`, dish)
}

// 論理削除。過去の注文履歴と売上統計には商品名が残る（5.20）
export function deleteDish(dishId) {
  return http.delete(`/admin/dishes/${dishId}`)
}

// data は { dishId, visible }（5.21）
export function updateDishVisibility(dishId, visible) {
  return http.patch(`/admin/dishes/${dishId}/visibility`, { visible })
}

// data は { dishId, soldOut }（5.22）
export function updateDishSoldOut(dishId, soldOut) {
  return http.patch(`/admin/dishes/${dishId}/sold-out`, { soldOut })
}

// ---- 商品画像 ----

// file は JPEG・PNG・WebP、2MB 以下。data は { imageUrl }。商品への設定は追加・更新 API で行う（5.23）
export function uploadImage(file) {
  const formData = new FormData()
  formData.append('file', file)
  // 共通の Content-Type（JSON）のままだと axios が FormData を JSON に変換するため、multipart を指定する。
  // 境界（boundary）付きのヘッダーはブラウザが付ける
  return http.post('/admin/images', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}
