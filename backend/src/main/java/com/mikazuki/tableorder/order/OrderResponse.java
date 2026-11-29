package com.mikazuki.tableorder.order;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 顧客向けの注文（API 詳細仕様 2.5）。店舗向けの項目（セッション・テーブル）を含まない。
 * 利用セッションの明細（5.8）でも使う。
 */
public record OrderResponse(long orderId, OffsetDateTime orderedAt, List<OrderItemResponse> items) {
}
