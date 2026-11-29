package com.mikazuki.tableorder.menu;

import com.mikazuki.tableorder.common.MaxCodePoints;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 商品の追加 API の入力（API 詳細仕様 5.18）。soldOut は受け取らない（初期値は false）。
 * sortOrder を省略するとそのカテゴリの最大 + 1、visible を省略すると true にする。
 */
public record AddDishRequest(
		@NotNull(message = "カテゴリを選択してください")
		Long categoryId,

		@NotBlank(message = "商品名を入力してください")
		@MaxCodePoints(value = 50, message = "商品名は 50 文字以内にしてください")
		String name,

		@NotNull(message = "価格を入力してください")
		@Min(value = 0, message = "価格は 0〜999999 円にしてください")
		@Max(value = 999999, message = "価格は 0〜999999 円にしてください")
		Integer price,

		@MaxCodePoints(value = 500, message = "説明は 500 文字以内にしてください")
		String description,

		@Pattern(regexp = DishInputs.IMAGE_URL_PATTERN, message = DishInputs.IMAGE_URL_MESSAGE)
		@Size(max = 255, message = DishInputs.IMAGE_URL_MESSAGE)
		String imageUrl,

		@Min(value = 0, message = "表示順は 0 以上にしてください")
		Integer sortOrder,

		Boolean visible) {

	public AddDishRequest {
		name = DishInputs.normalizeName(name);
		description = DishInputs.normalizeDescription(description);
	}
}
