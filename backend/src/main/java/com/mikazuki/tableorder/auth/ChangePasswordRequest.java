package com.mikazuki.tableorder.auth;

import jakarta.validation.constraints.NotEmpty;

/**
 * パスワード変更 API の入力（API 詳細仕様 5.4）。確認用の再入力は画面だけで照合するため受け取らない。
 * どちらも平文のため、toString でも出力しない。
 */
public record ChangePasswordRequest(
		@NotEmpty(message = "現在のパスワードを入力してください") String currentPassword,
		@NotEmpty(message = "新しいパスワードを入力してください") String newPassword) {

	@Override
	public String toString() {
		return "ChangePasswordRequest[currentPassword=***, newPassword=***]";
	}
}
