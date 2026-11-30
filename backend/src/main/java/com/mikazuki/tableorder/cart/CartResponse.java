package com.mikazuki.tableorder.cart;

import java.util.List;

import com.mikazuki.tableorder.common.TaxCalculator;

/**
 * カート（API 詳細仕様 2.3）。API のレスポンスと WebSocket の CART_UPDATED で同じ形を返す。
 */
public record CartResponse(List<CartItemResponse> items, int totalAmount, int taxAmount) {

	public static CartResponse from(List<CartItemRow> rows) {
		List<CartItemResponse> items = rows.stream().map(CartItemResponse::from).toList();
		int totalAmount = items.stream().mapToInt(CartItemResponse::subtotal).sum();
		return new CartResponse(items, totalAmount, TaxCalculator.taxAmount(totalAmount));
	}
}
