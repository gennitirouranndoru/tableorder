package com.mikazuki.tableorder.table;

import java.util.List;

/**
 * 店舗向けのテーブル一覧（API 詳細仕様 5.24）。
 */
public record DiningTableListResponse(List<DiningTableResponse> tables) {
}
