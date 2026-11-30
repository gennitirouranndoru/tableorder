package com.mikazuki.tableorder.menu;

import java.util.List;

/**
 * 顧客向けのメニュー（API 詳細仕様 4.4）。
 */
public record MenuResponse(List<MenuCategoryResponse> categories) {
}
