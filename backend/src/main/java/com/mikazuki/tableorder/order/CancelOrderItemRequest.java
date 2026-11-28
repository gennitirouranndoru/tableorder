package com.mikazuki.tableorder.order;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 注文明細の取消 API の入力（API 詳細仕様 5.7）。quantity は今回取り消す数量。
 * 有効数量以下であることは OrderService で検証する。
 */
public record CancelOrderItemRequest(
		@NotNull(message = "取り消す数量を入力してください")
		@Min(value = 1, message = "取り消す数量は 1 以上にしてください")
		Integer quantity) {
}
