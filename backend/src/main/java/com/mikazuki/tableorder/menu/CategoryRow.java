package com.mikazuki.tableorder.menu;

/**
 * カテゴリの検索結果（API 詳細仕様 5.12）。dishCount は論理削除されていない商品数。
 */
public class CategoryRow {

	private long categoryId;
	private String name;
	private int sortOrder;
	private int dishCount;

	public long getCategoryId() {
		return categoryId;
	}

	public void setCategoryId(long categoryId) {
		this.categoryId = categoryId;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public int getSortOrder() {
		return sortOrder;
	}

	public void setSortOrder(int sortOrder) {
		this.sortOrder = sortOrder;
	}

	public int getDishCount() {
		return dishCount;
	}

	public void setDishCount(int dishCount) {
		this.dishCount = dishCount;
	}
}
