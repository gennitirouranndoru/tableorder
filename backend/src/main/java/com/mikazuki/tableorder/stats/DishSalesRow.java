package com.mikazuki.tableorder.stats;

/**
 * 商品ごとの有効数量と金額の集計結果。
 */
public class DishSalesRow {

	private long dishId;
	private String dishName;
	private long quantity;
	private long amount;

	public long getDishId() {
		return dishId;
	}

	public void setDishId(long dishId) {
		this.dishId = dishId;
	}

	public String getDishName() {
		return dishName;
	}

	public void setDishName(String dishName) {
		this.dishName = dishName;
	}

	public long getQuantity() {
		return quantity;
	}

	public void setQuantity(long quantity) {
		this.quantity = quantity;
	}

	public long getAmount() {
		return amount;
	}

	public void setAmount(long amount) {
		this.amount = amount;
	}
}
