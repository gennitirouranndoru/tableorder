package com.mikazuki.tableorder.order;

import java.time.OffsetDateTime;
import java.util.List;

import com.mikazuki.tableorder.session.TableSessionStatus;

/**
 * 店舗向けの注文（API 詳細仕様 2.5）。注文一覧と WebSocket の ORDER_PLACED（店舗向け）で使う。
 */
public record AdminOrderResponse(long orderId, OffsetDateTime orderedAt, long sessionId,
		TableSessionStatus sessionStatus, long tableId, String tableName, List<OrderItemResponse> items) {
}
