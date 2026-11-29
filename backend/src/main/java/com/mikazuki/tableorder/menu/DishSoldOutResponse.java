package com.mikazuki.tableorder.menu;

/**
 * 売り切れの切り替え API の結果（API 詳細仕様 5.22）。
 */
public record DishSoldOutResponse(long dishId, boolean soldOut) {
}
