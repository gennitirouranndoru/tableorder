package com.mikazuki.tableorder.common;

/**
 * 業務エラー。共通の例外ハンドラーでエラーコードに応じたレスポンスに変換する（技術設計書 5.4）。
 */
public class BusinessException extends RuntimeException {

	private final ErrorCode errorCode;
	private final transient Object data;

	public BusinessException(ErrorCode errorCode) {
		this(errorCode, errorCode.getDefaultMessage(), null);
	}

	public BusinessException(ErrorCode errorCode, Object data) {
		this(errorCode, errorCode.getDefaultMessage(), data);
	}

	public BusinessException(ErrorCode errorCode, String message, Object data) {
		super(message);
		this.errorCode = errorCode;
		this.data = data;
	}

	public ErrorCode getErrorCode() {
		return errorCode;
	}

	public Object getData() {
		return data;
	}
}
