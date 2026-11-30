package com.mikazuki.tableorder.common;

import org.springframework.http.HttpStatus;

/**
 * エラーコードと HTTP ステータス、既定のメッセージ（技術設計書 9.2）。
 * 機能を実装するときに、その機能で使うコードを追加する。
 */
public enum ErrorCode {

	VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "入力内容を確認してください"),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "ログインしてください"),
	INVALID_PASSWORD(HttpStatus.UNAUTHORIZED, "パスワードが正しくありません"),
	FORBIDDEN(HttpStatus.FORBIDDEN, "この操作は許可されていません"),
	NOT_FOUND(HttpStatus.NOT_FOUND, "対象のデータが見つかりません"),
	INVALID_TABLE_TOKEN(HttpStatus.NOT_FOUND, "この QR コードは無効です。店員にお声がけください"),
	SESSION_CLOSED(HttpStatus.GONE, "ご利用は終了しました"),
	CART_EMPTY(HttpStatus.CONFLICT, "カートが空のため注文できません"),
	DISH_UNAVAILABLE(HttpStatus.CONFLICT, "ご注文いただけない商品が含まれています"),
	CATEGORY_HAS_DISHES(HttpStatus.CONFLICT, "商品が登録されているカテゴリは削除できません"),
	TABLE_IN_USE(HttpStatus.CONFLICT,
			"利用中のため削除できません。会計または強制クローズで利用を終了してから、もう一度お試しください"),
	REOPEN_NOT_ALLOWED(HttpStatus.CONFLICT, "この利用は再開できません"),
	ALREADY_CLOSED(HttpStatus.CONFLICT, "この利用はすでに会計済み、または強制クローズ済みです"),
	LOGIN_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "ログインの失敗が続いたため、しばらくログインできません"),
	CALL_TOO_FREQUENT(HttpStatus.TOO_MANY_REQUESTS, "呼び出し済みです。しばらくお待ちください"),
	INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "サーバーでエラーが発生しました。時間をおいて再度お試しください");

	private final HttpStatus status;
	private final String defaultMessage;

	ErrorCode(HttpStatus status, String defaultMessage) {
		this.status = status;
		this.defaultMessage = defaultMessage;
	}

	public HttpStatus getStatus() {
		return status;
	}

	public String getDefaultMessage() {
		return defaultMessage;
	}
}
