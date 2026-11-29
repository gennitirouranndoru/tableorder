package com.mikazuki.tableorder.stats;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.ValidationErrorData;

/**
 * 統計の集計期間（API 詳細仕様 1.2、5.29）。from の 0 時から to の終わりまで。日付は Asia/Tokyo。
 */
public record StatsPeriod(LocalDate from, LocalDate to) {

	public static StatsPeriod of(LocalDate from, LocalDate to) {
		if (from == null) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR, ValidationErrorData.of("from", "開始日を指定してください"));
		}
		if (to == null) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR, ValidationErrorData.of("to", "終了日を指定してください"));
		}
		if (from.isAfter(to)) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR,
					ValidationErrorData.of("to", "終了日は開始日以降の日付にしてください"));
		}
		return new StatsPeriod(from, to);
	}

	/** 期間の始まり（この日時を含む） */
	public LocalDateTime startInclusive() {
		return from.atStartOfDay();
	}

	/** 期間の終わり（この日時を含まない）。to の翌日の 0 時 */
	public LocalDateTime endExclusive() {
		return to.plusDays(1).atStartOfDay();
	}
}
