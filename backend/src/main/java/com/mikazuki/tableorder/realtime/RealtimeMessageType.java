package com.mikazuki.tableorder.realtime;

/**
 * WebSocket のメッセージ種別（技術設計書 10.3、API 詳細仕様 6）。
 */
public enum RealtimeMessageType {

	CART_UPDATED,
	ORDER_PLACED,
	ORDER_ITEM_CANCELLED,
	SESSION_CLOSED,
	CALL_CREATED,
	TABLE_STATUS_CHANGED
}
