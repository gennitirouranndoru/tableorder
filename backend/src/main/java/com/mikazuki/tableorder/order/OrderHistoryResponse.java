package com.mikazuki.tableorder.order;

import java.util.List;

/**
 * 顧客向けの注文履歴（API 詳細仕様 4.10）。orders は注文時刻の昇順。
 * totalAmount は明細の amount の合計で、取消分を含まない
 */
public record OrderHistoryResponse(List<OrderResponse> orders, int totalAmount, int taxAmount) {
}
