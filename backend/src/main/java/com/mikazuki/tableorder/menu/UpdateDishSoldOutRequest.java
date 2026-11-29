package com.mikazuki.tableorder.menu;

import jakarta.validation.constraints.NotNull;

/**
 * 売り切れの切り替え API の入力（API 詳細仕様 5.22）。
 */
public record UpdateDishSoldOutRequest(
		@NotNull(message = "売り切れかどうかを指定してください")
		Boolean soldOut) {
}
