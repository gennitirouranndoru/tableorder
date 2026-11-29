package com.mikazuki.tableorder.table;

/**
 * テーブルトークンの再発行の結果（API 詳細仕様 5.28）。
 */
public record RegenerateTableTokenResponse(long tableId, String tableName, String tableToken, String entryPath) {

	static RegenerateTableTokenResponse from(DiningTableRow row) {
		return new RegenerateTableTokenResponse(row.getTableId(), row.getTableName(), row.getTableToken(),
				EntryPath.of(row.getTableToken()));
	}
}
