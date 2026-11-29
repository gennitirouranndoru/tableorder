package com.mikazuki.tableorder.menu;

import java.util.List;

/**
 * 店舗側の商品一覧（API 詳細仕様 5.17）。
 */
public record DishListResponse(List<DishResponse> dishes) {
}
