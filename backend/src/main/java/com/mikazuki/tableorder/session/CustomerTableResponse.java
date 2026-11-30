package com.mikazuki.tableorder.session;

import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * 顧客向けのテーブルの状態（API 詳細仕様 4.1）。QR コードの読み取り先で、人数入力とメニューの振り分けに使う。
 */
public record CustomerTableResponse(String tableName, TableDisplayStatus displayStatus) {
}
