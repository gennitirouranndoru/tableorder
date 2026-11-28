package com.mikazuki.tableorder.common;

/**
 * すべての API が返す共通レスポンス（技術設計書 9.1）。
 */
public record ApiResponse<T>(String code, String message, T data) {

	private static final String SUCCESS_CODE = "SUCCESS";
	private static final String DEFAULT_SUCCESS_MESSAGE = "OK";

	public static <T> ApiResponse<T> success(T data) {
		return new ApiResponse<>(SUCCESS_CODE, DEFAULT_SUCCESS_MESSAGE, data);
	}

	public static <T> ApiResponse<T> success(String message, T data) {
		return new ApiResponse<>(SUCCESS_CODE, message, data);
	}

	public static ApiResponse<Object> error(ErrorCode errorCode) {
		return new ApiResponse<>(errorCode.name(), errorCode.getDefaultMessage(), null);
	}

	public static ApiResponse<Object> error(ErrorCode errorCode, String message, Object data) {
		return new ApiResponse<>(errorCode.name(), message, data);
	}
}
