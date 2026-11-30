package com.mikazuki.tableorder.session;

/**
 * 利用開始 API の結果（用語集「開始か参加かの結果」）。
 */
public enum SessionStartResult {

	/** 空席のテーブルで新しい利用セッションを作った */
	START,
	/** 利用中・会計待ちのテーブルの既存セッションに参加した */
	JOIN
}
