package com.mikazuki.tableorder.order;

import java.util.List;

/**
 * 当日の注文一覧 API の data（API 詳細仕様 5.6）。
 */
public record AdminOrderListResponse(List<AdminOrderResponse> orders) {
}
