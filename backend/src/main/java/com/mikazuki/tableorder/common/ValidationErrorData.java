package com.mikazuki.tableorder.common;

import java.util.List;

/**
 * VALIDATION_ERROR の data（API 詳細仕様 1.3）。
 */
public record ValidationErrorData(List<FieldError> fields) {

	public record FieldError(String field, String message) {
	}

	public static ValidationErrorData of(String field, String message) {
		return new ValidationErrorData(List.of(new FieldError(field, message)));
	}
}
