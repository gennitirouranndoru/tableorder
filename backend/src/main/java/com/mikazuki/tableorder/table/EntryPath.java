package com.mikazuki.tableorder.table;

/**
 * QR コードのパス（用語集 2）。ドメインを除いた顧客側の入口。
 */
final class EntryPath {

	private EntryPath() {
	}

	static String of(String tableToken) {
		return "/t/" + tableToken;
	}
}
