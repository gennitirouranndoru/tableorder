package com.mikazuki.tableorder.table;

/**
 * テーブルの追加に使う値。tableId は採番後に MyBatis が設定する。
 */
public class DiningTableInsertParam {

	private long tableId;
	private final String name;
	private final String tableToken;

	DiningTableInsertParam(String name, String tableToken) {
		this.name = name;
		this.tableToken = tableToken;
	}

	public long getTableId() {
		return tableId;
	}

	public void setTableId(long tableId) {
		this.tableId = tableId;
	}

	public String getName() {
		return name;
	}

	public String getTableToken() {
		return tableToken;
	}
}
