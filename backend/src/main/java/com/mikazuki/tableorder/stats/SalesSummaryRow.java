package com.mikazuki.tableorder.stats;

/**
 * 期間の売上合計・組数・客数の集計結果。
 */
public class SalesSummaryRow {

	private long totalSales;
	private long sessionCount;
	private long guestTotal;

	public long getTotalSales() {
		return totalSales;
	}

	public void setTotalSales(long totalSales) {
		this.totalSales = totalSales;
	}

	public long getSessionCount() {
		return sessionCount;
	}

	public void setSessionCount(long sessionCount) {
		this.sessionCount = sessionCount;
	}

	public long getGuestTotal() {
		return guestTotal;
	}

	public void setGuestTotal(long guestTotal) {
		this.guestTotal = guestTotal;
	}
}
