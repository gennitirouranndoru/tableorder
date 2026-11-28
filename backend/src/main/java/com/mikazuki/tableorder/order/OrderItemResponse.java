package com.mikazuki.tableorder.order;

/**
 * 注文明細（API 詳細仕様 2.4）。
 */
public record OrderItemResponse(long orderItemId, long dishId, String dishName, int unitPrice, int quantity,
		int cancelledQuantity, int effectiveQuantity, int amount) {

	public static OrderItemResponse from(OrderItem item) {
		return new OrderItemResponse(item.getId(), item.getDishId(), item.getDishName(), item.getUnitPrice(),
				item.getQuantity(), item.getCancelledQuantity(), item.effectiveQuantity(), item.amount());
	}
}
