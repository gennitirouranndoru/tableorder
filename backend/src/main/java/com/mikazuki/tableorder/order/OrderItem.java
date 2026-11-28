package com.mikazuki.tableorder.order;

/**
 * 注文明細（order_items）。商品名と単価は注文時点の値。
 */
public class OrderItem {

	private Long id;
	private Long orderId;
	private Long dishId;
	private String dishName;
	private int unitPrice;
	private int quantity;
	private int cancelledQuantity;

	/** 取消を除いた有効数量 */
	public int effectiveQuantity() {
		return quantity - cancelledQuantity;
	}

	/** 明細金額 = 単価 × 有効数量（技術設計書 7.5） */
	public int amount() {
		return unitPrice * effectiveQuantity();
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getOrderId() {
		return orderId;
	}

	public void setOrderId(Long orderId) {
		this.orderId = orderId;
	}

	public Long getDishId() {
		return dishId;
	}

	public void setDishId(Long dishId) {
		this.dishId = dishId;
	}

	public String getDishName() {
		return dishName;
	}

	public void setDishName(String dishName) {
		this.dishName = dishName;
	}

	public int getUnitPrice() {
		return unitPrice;
	}

	public void setUnitPrice(int unitPrice) {
		this.unitPrice = unitPrice;
	}

	public int getQuantity() {
		return quantity;
	}

	public void setQuantity(int quantity) {
		this.quantity = quantity;
	}

	public int getCancelledQuantity() {
		return cancelledQuantity;
	}

	public void setCancelledQuantity(int cancelledQuantity) {
		this.cancelledQuantity = cancelledQuantity;
	}
}
