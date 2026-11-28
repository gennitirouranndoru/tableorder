package com.mikazuki.tableorder.session;

/**
 * 利用セッション（table_sessions）のうち、状態の検証と配信先の特定に使う項目。
 */
public class TableSession {

	private Long id;
	private String sessionToken;
	private Long tableId;
	private TableSessionStatus status;

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getSessionToken() {
		return sessionToken;
	}

	public void setSessionToken(String sessionToken) {
		this.sessionToken = sessionToken;
	}

	public Long getTableId() {
		return tableId;
	}

	public void setTableId(Long tableId) {
		this.tableId = tableId;
	}

	public TableSessionStatus getStatus() {
		return status;
	}

	public void setStatus(TableSessionStatus status) {
		this.status = status;
	}
}
