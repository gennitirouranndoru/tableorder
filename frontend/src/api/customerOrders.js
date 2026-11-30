import http from './http'

// 顧客側の注文 API（API 詳細仕様 4.9、4.10）。セッショントークンをヘッダー X-Session-Token に付ける

function sessionHeaders(sessionToken) {
  return sessionToken ? { 'X-Session-Token': sessionToken } : {}
}

// カートの内容で注文を確定する。ボディは無い。
// data は { order, totalAmount, taxAmount, checkoutRequested }（4.9）。
// カートが空なら CART_EMPTY、売り切れなどの商品があれば DISH_UNAVAILABLE（data.dishes に該当商品）
export function placeOrder(sessionToken) {
  return http.post('/customer/orders', null, { headers: sessionHeaders(sessionToken) })
}

// 注文履歴を取得する（4.10）。data は { orders, totalAmount, taxAmount }。
// orders は注文時刻の昇順。totalAmount は取消分を除いた税込合計
export function fetchOrderHistory(sessionToken) {
  return http.get('/customer/orders', { headers: sessionHeaders(sessionToken) })
}
