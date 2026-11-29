package com.mikazuki.tableorder.menu;

import java.util.List;

/**
 * 店舗側のカテゴリ一覧（API 詳細仕様 5.12、5.16）。
 */
public record CategoryListResponse(List<CategoryResponse> categories) {
}
