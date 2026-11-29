import http from './http'

// 注文一覧と注文明細の取消（API 詳細仕様 5.6、5.7）

// date は「2026-11-29」の形（直近 7 日間）。data は { orders }。その日の注文が新しい順に入る
export function fetchOrders(date) {
  return http.get('/admin/orders', { params: { date } })
}

// quantity は今回取り消す数量。data は取消後の明細の数量・金額とセッションの合計
export function cancelOrderItem(orderItemId, quantity) {
  return http.post(`/admin/order-items/${orderItemId}/cancel`, { quantity })
}
