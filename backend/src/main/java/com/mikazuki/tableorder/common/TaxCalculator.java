package com.mikazuki.tableorder.common;

/**
 * 内消費税額の計算（US-16）。金額は税込の整数（円）で扱う。
 */
public final class TaxCalculator {

	/** 消費税率（店内飲食） */
	public static final int TAX_RATE_PERCENT = 10;

	private TaxCalculator() {
	}

	/** 税込合計から内消費税額を逆算する。floor(税込合計 × 10 ÷ 110) */
	public static int taxAmount(int totalAmount) {
		return Math.floorDiv(totalAmount * TAX_RATE_PERCENT, 100 + TAX_RATE_PERCENT);
	}
}
