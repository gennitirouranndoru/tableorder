package com.mikazuki.tableorder.call;

import jakarta.validation.constraints.NotNull;

/**
 * 店員を呼び出す API の入力（API 詳細仕様 4.11）。
 * 定義に無い種別は JSON の読み取りで失敗し、VALIDATION_ERROR になる。
 */
public record CreateStaffCallRequest(
		@NotNull(message = "呼び出しの種類を選んでください")
		StaffCallType callType) {
}
