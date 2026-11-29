package com.mikazuki.tableorder.common;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 例外を共通レスポンスに変換する（技術設計書 5.4）。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(BusinessException.class)
	public ResponseEntity<ApiResponse<Object>> handleBusinessException(BusinessException e) {
		ErrorCode errorCode = e.getErrorCode();
		return ResponseEntity.status(errorCode.getStatus())
				.body(ApiResponse.error(errorCode, e.getMessage(), e.getData()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiResponse<Object>> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
		List<ValidationErrorData.FieldError> fields = e.getBindingResult().getFieldErrors().stream()
				.map(error -> new ValidationErrorData.FieldError(error.getField(), error.getDefaultMessage()))
				.toList();
		return validationError(new ValidationErrorData(fields));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiResponse<Object>> handleHttpMessageNotReadable(HttpMessageNotReadableException e) {
		return validationError(ValidationErrorData.of("body", "リクエストの形式が正しくありません"));
	}

	// パスの ID に数値以外が渡された場合など
	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ApiResponse<Object>> handleMethodArgumentTypeMismatch(MethodArgumentTypeMismatchException e) {
		return validationError(ValidationErrorData.of(e.getName(), "値の形式が正しくありません"));
	}

	// 画像が multipart の上限（application.yml の 5MB）を超えた場合。
	// ただし本文が大きいと、Tomcat が残りの本文を読まずに接続を閉じる（maxSwallowSize）ため、
	// このレスポンスはクライアントに届かないことが多い。画面は送る前に 2MB 以下かを確かめるため、この動作で問題ないとする
	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ResponseEntity<ApiResponse<Object>> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException e) {
		return validationError(ValidationErrorData.of("file", "画像は 2MB 以下にしてください"));
	}

	// multipart/form-data でないリクエストを画像のアップロードに送った場合など
	@ExceptionHandler(MultipartException.class)
	public ResponseEntity<ApiResponse<Object>> handleMultipart(MultipartException e) {
		return validationError(ValidationErrorData.of("file", "画像を選択してください"));
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<ApiResponse<Object>> handleNoResourceFound(NoResourceFoundException e) {
		return ResponseEntity.status(ErrorCode.NOT_FOUND.getStatus()).body(ApiResponse.error(ErrorCode.NOT_FOUND));
	}

	// 想定外の例外は詳細を返さず、ログにだけ出す
	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiResponse<Object>> handleException(Exception e) {
		log.error("想定外のエラーが発生しました", e);
		return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.getStatus())
				.body(ApiResponse.error(ErrorCode.INTERNAL_ERROR));
	}

	private ResponseEntity<ApiResponse<Object>> validationError(ValidationErrorData data) {
		ErrorCode errorCode = ErrorCode.VALIDATION_ERROR;
		return ResponseEntity.status(errorCode.getStatus())
				.body(ApiResponse.error(errorCode, errorCode.getDefaultMessage(), data));
	}
}
