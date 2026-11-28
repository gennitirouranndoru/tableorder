import http from './http'

// 注文一覧と注文明細の取消（API 詳細仕様 5.6、5.7）

// data は { orders }。当日分の注文が新しい順に入る
export function fetchTodayOrders() {
  return http.get('/admin/orders')
}

// quantity は今回取り消す数量。data は取消後の明細の数量・金額とセッションの合計
export function cancelOrderItem(orderItemId, quantity) {
  return http.post(`/admin/order-items/${orderItemId}/cancel`, { quantity })
}
