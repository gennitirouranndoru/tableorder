package com.mikazuki.tableorder.dashboard;

import java.time.LocalDateTime;

/**
 * ダッシュボードのテーブル 1 行分の検索結果。空席のときは利用セッションの項目が null になる。
 */
public class DashboardTableRow {

	private long tableId;
	private String tableName;
	private Long sessionId;
	private Integer guestCount;
	private LocalDateTime startedAt;
	private Boolean checkoutRequested;
	private int totalAmount;
	private Long lastClosedSessionId;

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

	public Long getSessionId() {
		return sessionId;
	}

	public void setSessionId(Long sessionId) {
		this.sessionId = sessionId;
	}

	public Integer getGuestCount() {
		return guestCount;
	}

	public void setGuestCount(Integer guestCount) {
		this.guestCount = guestCount;
	}

	public LocalDateTime getStartedAt() {
		return startedAt;
	}

	public void setStartedAt(LocalDateTime startedAt) {
		this.startedAt = startedAt;
	}

	public Boolean getCheckoutRequested() {
		return checkoutRequested;
	}

	public void setCheckoutRequested(Boolean checkoutRequested) {
		this.checkoutRequested = checkoutRequested;
	}

	public int getTotalAmount() {
		return totalAmount;
	}

	public void setTotalAmount(int totalAmount) {
		this.totalAmount = totalAmount;
	}

	public Long getLastClosedSessionId() {
		return lastClosedSessionId;
	}

	public void setLastClosedSessionId(Long lastClosedSessionId) {
		this.lastClosedSessionId = lastClosedSessionId;
	}
}
