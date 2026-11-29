package com.mikazuki.tableorder.menu;

/**
 * 表示／非表示の切り替え API の結果（API 詳細仕様 5.21）。
 */
public record DishVisibilityResponse(long dishId, boolean visible) {
}
