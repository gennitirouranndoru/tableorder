package com.mikazuki.tableorder.menu;

/**
 * 店舗側のカテゴリ 1 件（API 詳細仕様 5.12）。
 */
public record CategoryResponse(long categoryId, String name, int sortOrder, int dishCount) {

	static CategoryResponse from(CategoryRow row) {
		return new CategoryResponse(row.getCategoryId(), row.getName(), row.getSortOrder(), row.getDishCount());
	}
}
