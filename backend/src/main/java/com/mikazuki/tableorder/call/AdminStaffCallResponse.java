package com.mikazuki.tableorder.call;

import java.time.OffsetDateTime;

/**
 * 店舗向けの呼び出し（API 詳細仕様 2.7）。ダッシュボードの履歴と WebSocket の CALL_CREATED で使う。
 */
public record AdminStaffCallResponse(long callId, long tableId, String tableName, long sessionId,
		StaffCallType callType, OffsetDateTime calledAt) {
}
