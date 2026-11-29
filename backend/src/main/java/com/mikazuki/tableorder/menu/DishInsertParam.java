package com.mikazuki.tableorder.menu;

/**
 * 商品の追加に使う値。dishId は追加後に採番した値が入る。
 */
public class DishInsertParam {

	private Long dishId;
	private final AddDishRequest request;
	private final boolean visible;

	DishInsertParam(AddDishRequest request) {
		this.request = request;
		this.visible = request.visible() == null || request.visible();
	}

	public Long getDishId() {
		return dishId;
	}

	public void setDishId(Long dishId) {
		this.dishId = dishId;
	}

	public AddDishRequest getRequest() {
		return request;
	}

	public boolean isVisible() {
		return visible;
	}
}
