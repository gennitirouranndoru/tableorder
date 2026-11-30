package com.mikazuki.tableorder.session;

import java.time.LocalDateTime;

/**
 * 利用セッションの開始に使う値。sessionId は採番後に MyBatis が設定する。
 */
public class TableSessionInsertParam {

	private long sessionId;
	private final String sessionToken;
	private final long tableId;
	private final int guestCount;
	private final LocalDateTime startedAt;

	TableSessionInsertParam(String sessionToken, long tableId, int guestCount, LocalDateTime startedAt) {
		this.sessionToken = sessionToken;
		this.tableId = tableId;
		this.guestCount = guestCount;
		this.startedAt = startedAt;
	}

	public long getSessionId() {
		return sessionId;
	}

	public void setSessionId(long sessionId) {
		this.sessionId = sessionId;
	}

	public String getSessionToken() {
		return sessionToken;
	}

	public long getTableId() {
		return tableId;
	}

	public int getGuestCount() {
		return guestCount;
	}

	public LocalDateTime getStartedAt() {
		return startedAt;
	}
}
