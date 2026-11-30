package com.mikazuki.tableorder.cart;

/**
 * カートに追加できるかの判定に使う商品の項目。論理削除した商品も取得する。
 */
public class CartDishRow {

	private long dishId;
	private String name;
	private boolean soldOut;
	private boolean visible;
	private boolean deleted;

	/** 売り切れ・非表示・論理削除のどれでもなければ追加できる（US-03） */
	public boolean isAvailable() {
		return !soldOut && visible && !deleted;
	}

	public long getDishId() {
		return dishId;
	}

	public void setDishId(long dishId) {
		this.dishId = dishId;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public boolean isSoldOut() {
		return soldOut;
	}

	public void setSoldOut(boolean soldOut) {
		this.soldOut = soldOut;
	}

	public boolean isVisible() {
		return visible;
	}

	public void setVisible(boolean visible) {
		this.visible = visible;
	}

	public boolean isDeleted() {
		return deleted;
	}

	public void setDeleted(boolean deleted) {
		this.deleted = deleted;
	}
}
