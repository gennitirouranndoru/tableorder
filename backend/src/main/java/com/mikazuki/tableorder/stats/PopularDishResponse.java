package com.mikazuki.tableorder.stats;

/**
 * 人気商品ランキングの 1 件（API 詳細仕様 5.30）。
 */
public record PopularDishResponse(int rank, long dishId, String dishName, long quantity, long amount) {
}
