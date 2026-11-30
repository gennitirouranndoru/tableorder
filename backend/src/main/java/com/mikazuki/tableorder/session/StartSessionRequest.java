package com.mikazuki.tableorder.session;

/**
 * 利用開始・参加 API の入力（API 詳細仕様 4.2）。
 * guestCount は空席のときだけ必要で、利用中・会計待ちのテーブルでは無視するため、
 * Bean Validation ではなく CustomerSessionService で検証する。
 */
public record StartSessionRequest(Integer guestCount) {

	/** 人数の下限（US-01） */
	public static final int MIN_GUEST_COUNT = 1;
	/** 人数の上限（US-01） */
	public static final int MAX_GUEST_COUNT = 20;
}
