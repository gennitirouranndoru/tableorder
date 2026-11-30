import http from './http'

// 顧客側の共有カート API（API 詳細仕様 4.5〜4.8）。
// セッショントークンをヘッダー X-Session-Token に付けて呼び出す（技術設計書 8.2）

// カートに入れられる 1 商品あたりの数量の範囲（API 詳細仕様 1.2）
export const MIN_QUANTITY = 1
export const MAX_QUANTITY = 20

function sessionHeaders(sessionToken) {
  return sessionToken ? { 'X-Session-Token': sessionToken } : {}
}

// 商品をカートに追加する。同じ商品があれば数量を加算する（4.6）。
// data は更新後のカート（2.3）。加算後に上限を超える場合は VALIDATION_ERROR、
// 売り切れ・非表示・削除済みの商品は DISH_UNAVAILABLE になる
export function addCartItem(sessionToken, dishId, quantity) {
  return http.post(
    '/customer/cart/items',
    { dishId, quantity },
    { headers: sessionHeaders(sessionToken) },
  )
}

// カートを取得する（4.5）。data はカート（2.3）
export function fetchCart(sessionToken) {
  return http.get('/customer/cart', { headers: sessionHeaders(sessionToken) })
}

// カートにある商品の数量を変更する（4.7）。quantity は変更後の数量。
// data は更新後のカート。カートに無い商品は NOT_FOUND になる
export function updateCartItem(sessionToken, dishId, quantity) {
  return http.patch(
    `/customer/cart/items/${dishId}`,
    { quantity },
    { headers: sessionHeaders(sessionToken) },
  )
}

// カートから商品を削除する（4.8）。data は更新後のカート。カートに無い商品は NOT_FOUND になる
export function removeCartItem(sessionToken, dishId) {
  return http.delete(`/customer/cart/items/${dishId}`, {
    headers: sessionHeaders(sessionToken),
  })
}
