package com.mikazuki.tableorder.dashboard;

import java.time.OffsetDateTime;

import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * ダッシュボードのテーブル（API 詳細仕様 2.6）。WebSocket の TABLE_STATUS_CHANGED でも使う。
 * 空席のときは sessionId、guestCount、startedAt が null、totalAmount が 0 になる。
 */
public record DashboardTableResponse(long tableId, String tableName, TableDisplayStatus displayStatus,
		Long sessionId, Integer guestCount, OffsetDateTime startedAt, boolean checkoutRequested,
		int totalAmount, Long lastClosedSessionId) {
}
