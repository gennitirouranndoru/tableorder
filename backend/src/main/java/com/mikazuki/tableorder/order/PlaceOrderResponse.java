package com.mikazuki.tableorder.order;

/**
 * 注文確定の結果（API 詳細仕様 4.9）。WebSocket の ORDER_PLACED（顧客向け）でも同じ形を送る。
 * totalAmount はこの利用セッションの確定済み合計。checkoutRequested は成功時 false
 */
public record PlaceOrderResponse(OrderResponse order, int totalAmount, int taxAmount, boolean checkoutRequested) {
}
