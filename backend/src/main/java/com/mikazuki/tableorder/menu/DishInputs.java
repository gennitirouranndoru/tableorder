package com.mikazuki.tableorder.menu;

/**
 * 商品の追加・更新 API で共通の入力の整え方と制約（API 詳細仕様 1.2）。
 */
final class DishInputs {

	/** 商品画像のパス。/images/ で始まることだけを確かめる（API 詳細仕様 5.18）。フォルダを含んでもよい */
	static final String IMAGE_URL_PATTERN = "^/images/.+$";
	static final String IMAGE_URL_MESSAGE = "商品画像のパスが正しくありません";

	private DishInputs() {
	}

	/** 商品名は前後の空白（全角を含む）を除く */
	static String normalizeName(String name) {
		return name == null ? null : name.strip();
	}

	/** 説明は空文字（空白だけを含む）を null にする */
	static String normalizeDescription(String description) {
		return description == null || description.isBlank() ? null : description;
	}
}
