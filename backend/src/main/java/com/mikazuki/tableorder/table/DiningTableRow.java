package com.mikazuki.tableorder.table;

/**
 * 店舗向けのテーブルの検索結果（API 詳細仕様 2.9）。空席のときは checkoutRequested が null になる。
 */
public class DiningTableRow {

	private long tableId;
	private String tableName;
	private String tableToken;
	private boolean hasOpenSession;
	private Boolean checkoutRequested;

	public long getTableId() {
		return tableId;
	}

	public void setTableId(long tableId) {
		this.tableId = tableId;
	}

	public String getTableName() {
		return tableName;
	}

	public void setTableName(String tableName) {
		this.tableName = tableName;
	}

	public String getTableToken() {
		return tableToken;
	}

	public void setTableToken(String tableToken) {
		this.tableToken = tableToken;
	}

	public boolean isHasOpenSession() {
		return hasOpenSession;
	}

	public void setHasOpenSession(boolean hasOpenSession) {
		this.hasOpenSession = hasOpenSession;
	}

	public Boolean getCheckoutRequested() {
		return checkoutRequested;
	}

	public void setCheckoutRequested(Boolean checkoutRequested) {
		this.checkoutRequested = checkoutRequested;
	}
}
