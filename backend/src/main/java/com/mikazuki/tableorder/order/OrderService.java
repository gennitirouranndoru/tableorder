package com.mikazuki.tableorder.order;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.TaxCalculator;
import com.mikazuki.tableorder.common.ValidationErrorData;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.dashboard.DashboardService;
import com.mikazuki.tableorder.dashboard.DashboardTableResponse;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.session.TableSession;
import com.mikazuki.tableorder.session.TableSessionMapper;
import com.mikazuki.tableorder.session.TableSessionStatus;

/**
 * 店舗側の注文一覧（US-13）と注文明細の取消（US-14）。
 */
@Service
public class OrderService {

	private final OrderMapper orderMapper;
	private final TableSessionMapper tableSessionMapper;
	private final DashboardService dashboardService;
	private final RealtimePublisher realtimePublisher;
	private final Clock clock;

	public OrderService(OrderMapper orderMapper, TableSessionMapper tableSessionMapper,
			DashboardService dashboardService, RealtimePublisher realtimePublisher, Clock clock) {
		this.orderMapper = orderMapper;
		this.tableSessionMapper = tableSessionMapper;
		this.dashboardService = dashboardService;
		this.realtimePublisher = realtimePublisher;
		this.clock = clock;
	}

	/** 当日（Asia/Tokyo の 0 時から翌日 0 時まで）の注文。新しい順（API 詳細仕様 5.6） */
	@Transactional(readOnly = true)
	public AdminOrderListResponse getTodayOrders() {
		LocalDateTime from = LocalDate.now(clock).atStartOfDay();
		List<AdminOrderRow> rows = orderMapper.selectAdminOrders(from, from.plusDays(1));
		if (rows.isEmpty()) {
			return new AdminOrderListResponse(List.of());
		}

		List<Long> orderIds = rows.stream().map(AdminOrderRow::getOrderId).toList();
		Map<Long, List<OrderItemResponse>> itemsByOrderId = orderMapper.selectItemsByOrderIds(orderIds).stream()
				.collect(Collectors.groupingBy(OrderItem::getOrderId,
						Collectors.mapping(OrderItemResponse::from, Collectors.toList())));

		List<AdminOrderResponse> orders = rows.stream()
				.map(row -> new AdminOrderResponse(row.getOrderId(), toOffsetDateTime(row.getOrderedAt()),
						row.getSessionId(), row.getSessionStatus(), row.getTableId(), row.getTableName(),
						itemsByOrderId.getOrDefault(row.getOrderId(), List.of())))
				.toList();
		return new AdminOrderListResponse(orders);
	}

	/**
	 * 注文明細を指定した数量だけ取り消す（API 詳細仕様 5.7）。
	 * 利用セッションの行をロックしてから状態を検証し、会計・強制クローズと同時に行われても矛盾しないようにする
	 * （技術設計書 5.5）。
	 */
	@Transactional
	public CancelOrderItemResponse cancelOrderItem(long orderItemId, int quantity) {
		Long sessionId = orderMapper.selectSessionIdByOrderItemId(orderItemId);
		if (sessionId == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		TableSession session = tableSessionMapper.selectByIdForUpdate(sessionId);
		if (session.getStatus() != TableSessionStatus.OPEN) {
			throw new BusinessException(ErrorCode.ALREADY_CLOSED);
		}

		// セッションのロックを取った後に読み直し、同時に取り消された数量も含めて検証する
		OrderItem item = orderMapper.selectItemByIdForUpdate(orderItemId);
		if (quantity > item.effectiveQuantity()) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR,
					ValidationErrorData.of("quantity", "取り消す数量は残りの数量（%d）以下にしてください"
							.formatted(item.effectiveQuantity())));
		}
		orderMapper.addCancelledQuantity(orderItemId, quantity);
		item.setCancelledQuantity(item.getCancelledQuantity() + quantity);

		int totalAmount = orderMapper.selectTotalAmount(sessionId);
		CancelOrderItemResponse response = new CancelOrderItemResponse(item.getId(), item.getOrderId(), sessionId,
				item.getCancelledQuantity(), item.effectiveQuantity(), item.amount(), totalAmount,
				TaxCalculator.taxAmount(totalAmount));

		// 合計金額が変わるため、顧客端末と店舗側の画面に知らせる（技術設計書 10.3）。送信はコミット後
		realtimePublisher.sendToSession(session.getSessionToken(), RealtimeMessageType.ORDER_ITEM_CANCELLED,
				response);
		DashboardTableResponse table = dashboardService.getTable(session.getTableId());
		if (table != null) {
			realtimePublisher.sendToAdmin(RealtimeMessageType.TABLE_STATUS_CHANGED, table);
		}
		return response;
	}

	private static OffsetDateTime toOffsetDateTime(LocalDateTime dateTime) {
		return dateTime.atZone(ClockConfig.ZONE_ID).toOffsetDateTime();
	}
}
