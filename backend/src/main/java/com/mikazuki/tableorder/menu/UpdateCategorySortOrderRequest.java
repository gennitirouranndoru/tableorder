package com.mikazuki.tableorder.menu;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/**
 * カテゴリの表示順の一括更新 API の入力（API 詳細仕様 5.16）。
 * 全カテゴリを 1 回ずつ含むことは AdminCategoryService で検証する。
 */
public record UpdateCategorySortOrderRequest(
		@NotNull(message = "カテゴリの並び順を指定してください")
		List<Long> categoryIds) {
}
