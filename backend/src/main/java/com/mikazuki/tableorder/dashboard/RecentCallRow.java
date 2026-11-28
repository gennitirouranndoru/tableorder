package com.mikazuki.tableorder.dashboard;

import java.time.LocalDateTime;

import com.mikazuki.tableorder.call.StaffCallType;

/**
 * 呼び出し履歴 1 件分の検索結果。
 */
public class RecentCallRow {

	private long callId;
	private long tableId;
	private String tableName;
	private long sessionId;
	private StaffCallType callType;
	private LocalDateTime calledAt;

	public long getCallId() {
		return callId;
	}

	public void setCallId(long callId) {
		this.callId = callId;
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

	public long getSessionId() {
		return sessionId;
	}

	public void setSessionId(long sessionId) {
		this.sessionId = sessionId;
	}

	public StaffCallType getCallType() {
		return callType;
	}

	public void setCallType(StaffCallType callType) {
		this.callType = callType;
	}

	public LocalDateTime getCalledAt() {
		return calledAt;
	}

	public void setCalledAt(LocalDateTime calledAt) {
		this.calledAt = calledAt;
	}
}
