package com.mikazuki.tableorder.table;

/**
 * 店舗向けのテーブル 1 件（API 詳細仕様 2.9）。
 */
public record DiningTableResponse(long tableId, String tableName, String tableToken, String entryPath,
		TableDisplayStatus displayStatus) {

	static DiningTableResponse from(DiningTableRow row) {
		return new DiningTableResponse(row.getTableId(), row.getTableName(), row.getTableToken(),
				EntryPath.of(row.getTableToken()),
				TableDisplayStatus.of(row.isHasOpenSession(), Boolean.TRUE.equals(row.getCheckoutRequested())));
	}
}
