package com.mikazuki.tableorder.session;

import java.time.LocalDateTime;

/**
 * 顧客向けセッション（API 詳細仕様 2.1）の検索結果。
 */
public class CustomerSessionRow {

	private String sessionToken;
	private String tableName;
	private int guestCount;
	private boolean checkoutRequested;
	private LocalDateTime startedAt;

	public String getSessionToken() {
		return sessionToken;
	}

	public void setSessionToken(String sessionToken) {
		this.sessionToken = sessionToken;
	}

	public String getTableName() {
		return tableName;
	}

	public void setTableName(String tableName) {
		this.tableName = tableName;
	}

	public int getGuestCount() {
		return guestCount;
	}

	public void setGuestCount(int guestCount) {
		this.guestCount = guestCount;
	}

	public boolean isCheckoutRequested() {
		return checkoutRequested;
	}

	public void setCheckoutRequested(boolean checkoutRequested) {
		this.checkoutRequested = checkoutRequested;
	}

	public LocalDateTime getStartedAt() {
		return startedAt;
	}

	public void setStartedAt(LocalDateTime startedAt) {
		this.startedAt = startedAt;
	}
}
