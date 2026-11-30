package com.mikazuki.tableorder.menu;

import java.util.List;

/**
 * 顧客向けメニューのカテゴリ（API 詳細仕様 4.4）。
 */
public record MenuCategoryResponse(long categoryId, String name, int sortOrder, List<MenuDishResponse> dishes) {
}
