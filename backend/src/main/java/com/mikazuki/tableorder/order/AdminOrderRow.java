package com.mikazuki.tableorder.order;

import java.time.LocalDateTime;

import com.mikazuki.tableorder.session.TableSessionStatus;

/**
 * 店舗向けの注文 1 件分の検索結果（明細を除く）。
 */
public class AdminOrderRow {

	private long orderId;
	private LocalDateTime orderedAt;
	private long sessionId;
	private TableSessionStatus sessionStatus;
	private long tableId;
	private String tableName;

	public long getOrderId() {
		return orderId;
	}

	public void setOrderId(long orderId) {
		this.orderId = orderId;
	}

	public LocalDateTime getOrderedAt() {
		return orderedAt;
	}

	public void setOrderedAt(LocalDateTime orderedAt) {
		this.orderedAt = orderedAt;
	}

	public long getSessionId() {
		return sessionId;
	}

	public void setSessionId(long sessionId) {
		this.sessionId = sessionId;
	}

	public TableSessionStatus getSessionStatus() {
		return sessionStatus;
	}

	public void setSessionStatus(TableSessionStatus sessionStatus) {
		this.sessionStatus = sessionStatus;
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
}
