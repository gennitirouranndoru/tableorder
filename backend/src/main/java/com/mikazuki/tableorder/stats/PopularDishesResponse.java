package com.mikazuki.tableorder.stats;

import java.util.List;

/**
 * 人気商品を取得する API の data（API 詳細仕様 5.30）。
 */
public record PopularDishesResponse(List<PopularDishResponse> byQuantity, List<PopularDishResponse> byAmount) {
}
