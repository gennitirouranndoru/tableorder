package com.mikazuki.tableorder.session;

import java.time.OffsetDateTime;
import java.util.List;

import com.mikazuki.tableorder.order.OrderResponse;
import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * 利用セッションの明細 API の data（API 詳細仕様 5.8）。
 *
 * @param status        このセッションの状態
 * @param displayStatus テーブルの現在の表示状態（このセッションが終了済みでも、テーブルの今の状態を返す）
 * @param closedAt      利用中は null
 * @param orders        注文時刻の昇順
 * @param canReopen     このセッションがテーブルで最後に終了したセッションで、テーブルに OPEN が無いとき true
 */
public record SessionDetailResponse(long sessionId, long tableId, String tableName, String storeName,
		int guestCount, TableSessionStatus status, TableDisplayStatus displayStatus, boolean checkoutRequested,
		OffsetDateTime startedAt, OffsetDateTime closedAt, List<OrderResponse> orders, int totalAmount,
		int taxAmount, boolean canReopen) {
}
