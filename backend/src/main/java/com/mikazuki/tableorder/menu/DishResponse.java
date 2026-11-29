package com.mikazuki.tableorder.menu;

/**
 * 店舗向けの商品（API 詳細仕様 2.8）。
 */
public record DishResponse(long dishId, long categoryId, String categoryName, String name, int price,
		String description, String imageUrl, int sortOrder, boolean visible, boolean soldOut) {

	static DishResponse from(DishRow row) {
		return new DishResponse(row.getDishId(), row.getCategoryId(), row.getCategoryName(), row.getName(),
				row.getPrice(), row.getDescription(), row.getImageUrl(), row.getSortOrder(), row.isVisible(),
				row.isSoldOut());
	}
}
