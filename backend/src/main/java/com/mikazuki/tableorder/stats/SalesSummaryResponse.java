package com.mikazuki.tableorder.stats;

/**
 * 売上の合計を取得する API の data（API 詳細仕様 5.29）。
 */
public record SalesSummaryResponse(String from, String to, long totalSales, long sessionCount, long guestTotal,
		long averageSpendPerGuest) {
}
