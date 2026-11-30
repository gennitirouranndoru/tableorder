package com.mikazuki.tableorder.cart;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * カートに商品を追加する API の入力（API 詳細仕様 4.6）。quantity は今回足す数量。
 * 加算後も上限以下であることは CartService で検証する。
 */
public record AddCartItemRequest(
		@NotNull(message = "商品を指定してください")
		Long dishId,

		@NotNull(message = "数量を指定してください")
		@Min(value = CartService.MIN_QUANTITY, message = AddCartItemRequest.QUANTITY_RANGE_MESSAGE)
		@Max(value = CartService.MAX_QUANTITY, message = AddCartItemRequest.QUANTITY_RANGE_MESSAGE)
		Integer quantity) {

	static final String QUANTITY_RANGE_MESSAGE = "数量は " + CartService.MIN_QUANTITY + "〜"
			+ CartService.MAX_QUANTITY + " にしてください";
}
