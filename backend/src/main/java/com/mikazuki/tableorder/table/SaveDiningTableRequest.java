package com.mikazuki.tableorder.table;

import com.mikazuki.tableorder.common.MaxCodePoints;

import jakarta.validation.constraints.NotBlank;

/**
 * テーブルの追加・更新 API の入力（API 詳細仕様 5.25、5.26）。
 * 前後の空白（全角を含む）を除いてから文字数を検証する（API 詳細仕様 1.2）。
 */
public record SaveDiningTableRequest(
		@NotBlank(message = "テーブル名を入力してください")
		@MaxCodePoints(value = 30, message = "テーブル名は 30 文字以内にしてください")
		String name) {

	public SaveDiningTableRequest {
		name = name == null ? null : name.strip();
	}
}
