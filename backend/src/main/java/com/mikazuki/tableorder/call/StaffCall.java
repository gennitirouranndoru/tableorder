package com.mikazuki.tableorder.call;

import java.time.LocalDateTime;

/**
 * 呼び出し（staff_calls）。顧客が呼び出すたびに 1 件。
 */
public class StaffCall {

	private Long id;
	private Long sessionId;
	private StaffCallType callType;
	private LocalDateTime calledAt;

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getSessionId() {
		return sessionId;
	}

	public void setSessionId(Long sessionId) {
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
