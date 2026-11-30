package com.mikazuki.tableorder.session;

import java.time.OffsetDateTime;

import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * 顧客向けセッション（API 詳細仕様 2.1）。現在の利用セッションを取得する API（4.3）の出力。
 */
public record CustomerSessionResponse(
		String sessionToken,
		String tableName,
		int guestCount,
		TableDisplayStatus displayStatus,
		boolean checkoutRequested,
		OffsetDateTime startedAt) {
}
