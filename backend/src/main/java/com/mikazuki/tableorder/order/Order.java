package com.mikazuki.tableorder.order;

import java.time.LocalDateTime;

/**
 * 注文（orders）。1 回の注文確定で 1 件。
 */
public class Order {

	private Long id;
	private Long sessionId;
	private LocalDateTime orderedAt;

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

	public LocalDateTime getOrderedAt() {
		return orderedAt;
	}

	public void setOrderedAt(LocalDateTime orderedAt) {
		this.orderedAt = orderedAt;
	}
}
