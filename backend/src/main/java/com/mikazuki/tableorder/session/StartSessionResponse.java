package com.mikazuki.tableorder.session;

import java.time.OffsetDateTime;

import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * 利用開始・参加 API の出力（API 詳細仕様 2.1 に result を足したもの、4.2）。
 */
public record StartSessionResponse(
		String sessionToken,
		String tableName,
		int guestCount,
		TableDisplayStatus displayStatus,
		boolean checkoutRequested,
		OffsetDateTime startedAt,
		SessionStartResult result) {
}
