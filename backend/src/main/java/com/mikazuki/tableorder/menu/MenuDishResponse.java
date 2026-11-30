package com.mikazuki.tableorder.menu;

/**
 * 顧客向けメニューの商品（API 詳細仕様 2.2）。表示／非表示は返さない。
 */
public record MenuDishResponse(long dishId, String name, int price, String description, String imageUrl,
		boolean soldOut, int sortOrder) {

	static MenuDishResponse from(DishRow row) {
		return new MenuDishResponse(row.getDishId(), row.getName(), row.getPrice(), row.getDescription(),
				row.getImageUrl(), row.isSoldOut(), row.getSortOrder());
	}
}
