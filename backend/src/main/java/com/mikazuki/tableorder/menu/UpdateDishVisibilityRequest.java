package com.mikazuki.tableorder.menu;

import jakarta.validation.constraints.NotNull;

/**
 * 表示／非表示の切り替え API の入力（API 詳細仕様 5.21）。
 */
public record UpdateDishVisibilityRequest(
		@NotNull(message = "表示するかどうかを指定してください")
		Boolean visible) {
}
