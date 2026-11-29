package com.mikazuki.tableorder.menu;

import com.mikazuki.tableorder.common.MaxCodePoints;

import jakarta.validation.constraints.NotBlank;

/**
 * カテゴリの追加・更新 API の入力（API 詳細仕様 5.13、5.14）。
 * 前後の空白（全角を含む）を除いてから文字数を検証する（API 詳細仕様 1.2）。
 */
public record SaveCategoryRequest(
		@NotBlank(message = "カテゴリ名を入力してください")
		@MaxCodePoints(value = 30, message = "カテゴリ名は 30 文字以内にしてください")
		String name) {

	public SaveCategoryRequest {
		name = name == null ? null : name.strip();
	}
}
