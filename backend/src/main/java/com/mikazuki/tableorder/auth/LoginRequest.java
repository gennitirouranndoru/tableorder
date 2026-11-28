package com.mikazuki.tableorder.auth;

import jakarta.validation.constraints.NotEmpty;

/**
 * ログイン API の入力（API 詳細仕様 5.1）。password は平文のため、toString でも出力しない。
 */
public record LoginRequest(@NotEmpty(message = "パスワードを入力してください") String password) {

	@Override
	public String toString() {
		return "LoginRequest[password=***]";
	}
}
