package com.mikazuki.tableorder.stats;

import java.util.List;

/**
 * 時間帯別売上を取得する API の data（API 詳細仕様 5.31）。
 */
public record HourlySalesResponse(String from, String to, List<Hour> hours) {

	/** 1 時間分の売上。hour は 0〜23 */
	public record Hour(int hour, long totalSales, long sessionCount) {
	}
}
