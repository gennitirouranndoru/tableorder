package com.mikazuki.tableorder.session;

import java.time.OffsetDateTime;

/**
 * 直前の利用を再開する API の data（API 詳細仕様 5.11）。
 *
 * @param status            OPEN
 * @param checkoutRequested false
 * @param startedAt         元の利用開始日時（再開しても変わらない）
 * @param closedAt          null
 */
public record ReopenSessionResponse(long sessionId, long tableId, String tableName, int guestCount,
		TableSessionStatus status, boolean checkoutRequested, OffsetDateTime startedAt, OffsetDateTime closedAt) {
}
