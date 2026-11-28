package com.mikazuki.tableorder.order;

/**
 * 注文明細の取消 API の data（API 詳細仕様 5.7）。WebSocket の ORDER_ITEM_CANCELLED（顧客向け）でも使う。
 * amount はこの明細の残額、totalAmount と taxAmount は利用セッション全体の値。
 */
public record CancelOrderItemResponse(long orderItemId, long orderId, long sessionId, int cancelledQuantity,
		int effectiveQuantity, int amount, int totalAmount, int taxAmount) {
}
