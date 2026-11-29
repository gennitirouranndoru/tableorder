package com.mikazuki.tableorder.session;

import java.time.LocalDateTime;

/**
 * 利用セッションの明細（API 詳細仕様 5.8）の検索結果。注文を除く。
 * openSessionId・openSessionCheckoutRequested は、同じテーブルで現在 OPEN の利用セッションの値
 * （このセッション自身の場合もある。無ければ null）。
 */
public class SessionDetailRow {

	private long sessionId;
	private long tableId;
	private String tableName;
	private boolean tableDeleted;
	private int guestCount;
	private TableSessionStatus status;
	private boolean checkoutRequested;
	private LocalDateTime startedAt;
	private LocalDateTime closedAt;
	private Long openSessionId;
	private Boolean openSessionCheckoutRequested;
	private Long lastClosedSessionId;

	public long getSessionId() {
		return sessionId;
	}

	public void setSessionId(long sessionId) {
		this.sessionId = sessionId;
	}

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

	public boolean isTableDeleted() {
		return tableDeleted;
	}

	public void setTableDeleted(boolean tableDeleted) {
		this.tableDeleted = tableDeleted;
	}

	public int getGuestCount() {
		return guestCount;
	}

	public void setGuestCount(int guestCount) {
		this.guestCount = guestCount;
	}

	public TableSessionStatus getStatus() {
		return status;
	}

	public void setStatus(TableSessionStatus status) {
		this.status = status;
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

	public LocalDateTime getClosedAt() {
		return closedAt;
	}

	public void setClosedAt(LocalDateTime closedAt) {
		this.closedAt = closedAt;
	}

	public Long getOpenSessionId() {
		return openSessionId;
	}

	public void setOpenSessionId(Long openSessionId) {
		this.openSessionId = openSessionId;
	}

	public Boolean getOpenSessionCheckoutRequested() {
		return openSessionCheckoutRequested;
	}

	public void setOpenSessionCheckoutRequested(Boolean openSessionCheckoutRequested) {
		this.openSessionCheckoutRequested = openSessionCheckoutRequested;
	}

	public Long getLastClosedSessionId() {
		return lastClosedSessionId;
	}

	public void setLastClosedSessionId(Long lastClosedSessionId) {
		this.lastClosedSessionId = lastClosedSessionId;
	}
}
