package com.mikazuki.tableorder.session;

/**
 * 利用セッションの状態（用語集 3）。
 */
public enum TableSessionStatus {

	/** 利用中。会計待ちも含む */
	OPEN,
	/** 会計済み */
	PAID,
	/** 強制クローズ */
	FORCE_CLOSED
}
