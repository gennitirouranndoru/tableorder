package com.mikazuki.tableorder.cart;

/**
 * カート明細（API 詳細仕様 2.3 の items）。商品名・価格は現在の値、subtotal は price × quantity。
 */
public record CartItemResponse(
		long dishId,
		String dishName,
		int price,
		String imageUrl,
		int quantity,
		int subtotal,
		boolean soldOut,
		boolean visible,
		boolean deleted) {

	public static CartItemResponse from(CartItemRow row) {
		return new CartItemResponse(row.getDishId(), row.getDishName(), row.getPrice(), row.getImageUrl(),
				row.getQuantity(), row.getPrice() * row.getQuantity(), row.isSoldOut(), row.isVisible(),
				row.isDeleted());
	}
}
