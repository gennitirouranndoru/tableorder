package com.mikazuki.tableorder.stats;

/**
 * 時間帯ごとの売上と組数の集計結果。
 */
public class HourlySalesRow {

	private int hour;
	private long totalSales;
	private long sessionCount;

	public int getHour() {
		return hour;
	}

	public void setHour(int hour) {
		this.hour = hour;
	}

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
}
