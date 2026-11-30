package com.mikazuki.tableorder.cart;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * カートの数量を変更する API の入力（API 詳細仕様 4.7）。quantity は変更後の数量。
 */
public record UpdateCartItemRequest(
		@NotNull(message = "数量を指定してください")
		@Min(value = CartService.MIN_QUANTITY, message = AddCartItemRequest.QUANTITY_RANGE_MESSAGE)
		@Max(value = CartService.MAX_QUANTITY, message = AddCartItemRequest.QUANTITY_RANGE_MESSAGE)
		Integer quantity) {
}
