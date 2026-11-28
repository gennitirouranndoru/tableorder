package com.mikazuki.tableorder.table;

/**
 * テーブルの表示状態（用語集 3）。DB には保存せず、利用セッションから求める。
 */
public enum TableDisplayStatus {

	/** OPEN の利用セッションが無い */
	VACANT,
	/** OPEN の利用セッションがあり、会計待ちではない */
	IN_USE,
	/** OPEN の利用セッションがあり、会計待ち */
	CHECKOUT_REQUESTED;

	/**
	 * @param hasOpenSession    OPEN の利用セッションがあるか
	 * @param checkoutRequested その利用セッションが会計待ちか
	 */
	public static TableDisplayStatus of(boolean hasOpenSession, boolean checkoutRequested) {
		if (!hasOpenSession) {
			return VACANT;
		}
		return checkoutRequested ? CHECKOUT_REQUESTED : IN_USE;
	}
}
