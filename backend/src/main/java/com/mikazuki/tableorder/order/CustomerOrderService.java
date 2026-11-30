package com.mikazuki.tableorder.order;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.cart.CartItemRow;
import com.mikazuki.tableorder.cart.CartMapper;
import com.mikazuki.tableorder.cart.CartResponse;
import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.DishUnavailableData;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.TaxCalculator;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.dashboard.DashboardService;
import com.mikazuki.tableorder.dashboard.DashboardTableResponse;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.session.CustomerSessionService;
import com.mikazuki.tableorder.session.TableSession;
import com.mikazuki.tableorder.session.TableSessionMapper;
import com.mikazuki.tableorder.session.TableSessionStatus;

/**
 * 顧客側の注文確定（F-C-05、F-C-06、US-05、US-06）と注文履歴（F-C-07、US-07）。
 */
@Service
public class CustomerOrderService {

	private final OrderMapper orderMapper;
	private final OrderService orderService;
	private final CartMapper cartMapper;
	private final TableSessionMapper tableSessionMapper;
	private final CustomerSessionService customerSessionService;
	private final DashboardService dashboardService;
	private final RealtimePublisher realtimePublisher;
	private final Clock clock;

	public CustomerOrderService(OrderMapper orderMapper, OrderService orderService, CartMapper cartMapper,
			TableSessionMapper tableSessionMapper, CustomerSessionService customerSessionService,
			DashboardService dashboardService, RealtimePublisher realtimePublisher, Clock clock) {
		this.orderMapper = orderMapper;
		this.orderService = orderService;
		this.cartMapper = cartMapper;
		this.tableSessionMapper = tableSessionMapper;
		this.customerSessionService = customerSessionService;
		this.dashboardService = dashboardService;
		this.realtimePublisher = realtimePublisher;
		this.clock = clock;
	}

	/**
	 * カートの内容で注文を確定する（API 詳細仕様 4.9）。
	 * 利用セッションの行をロックしてからカートを読み、注文の作成とカートのクリアを同じトランザクションで行う。
	 * 同時に確定した後発の要求はカートが空のため CART_EMPTY になり、二重注文にならない（技術設計書 5.5）
	 */
	@Transactional
	public PlaceOrderResponse placeOrder(String sessionToken) {
		TableSession session = customerSessionService.lockOpenSession(sessionToken);

		List<CartItemRow> cartItems = cartMapper.selectItems(session.getId());
		if (cartItems.isEmpty()) {
			throw new BusinessException(ErrorCode.CART_EMPTY);
		}
		rejectUnavailableDishes(cartItems);

		// DB の DATETIME は秒までのため、返す値も秒にそろえる
		LocalDateTime orderedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		Order order = new Order();
		order.setSessionId(session.getId());
		order.setOrderedAt(orderedAt);
		orderMapper.insertOrder(order);
		// 注文時点の商品名と単価を保存する（技術設計書 7.3）
		orderMapper.insertItems(order.getId(), cartItems.stream().map(CustomerOrderService::toOrderItem).toList());
		cartMapper.deleteAll(session.getId());
		// 会計待ちでも追加注文できる。注文したら利用中に戻す（US-06）
		tableSessionMapper.clearCheckoutRequested(session.getId());

		List<OrderItemResponse> items = orderMapper.selectItemsByOrderIds(List.of(order.getId())).stream()
				.map(OrderItemResponse::from)
				.toList();
		OrderResponse orderResponse = new OrderResponse(order.getId(),
				orderedAt.atZone(ClockConfig.ZONE_ID).toOffsetDateTime(), items);
		int totalAmount = orderMapper.selectTotalAmount(session.getId());
		PlaceOrderResponse response = new PlaceOrderResponse(orderResponse, totalAmount,
				TaxCalculator.taxAmount(totalAmount), false);

		publish(session, response);
		return response;
	}

	/**
	 * 利用セッションの注文履歴（API 詳細仕様 4.10、US-07）。
	 * 合計は返す明細の amount から求め、一覧と合計が食い違わないようにする
	 */
	@Transactional(readOnly = true)
	public OrderHistoryResponse getOrderHistory(String sessionToken) {
		TableSession session = customerSessionService.getOpenSession(sessionToken);
		List<OrderResponse> orders = orderService.getSessionOrders(session.getId());
		int totalAmount = orders.stream()
				.flatMap(order -> order.items().stream())
				.mapToInt(OrderItemResponse::amount)
				.sum();
		return new OrderHistoryResponse(orders, totalAmount, TaxCalculator.taxAmount(totalAmount));
	}

	// 売り切れ・非表示・削除済みの商品が 1 つでもあれば、該当する商品をすべて返して拒否する（US-05 受け入れ条件 4）
	private static void rejectUnavailableDishes(List<CartItemRow> cartItems) {
		List<DishUnavailableData.Dish> unavailable = cartItems.stream()
				.filter(item -> item.isSoldOut() || !item.isVisible() || item.isDeleted())
				.map(item -> new DishUnavailableData.Dish(item.getDishId(), item.getDishName(), item.isSoldOut(),
						item.isVisible(), item.isDeleted()))
				.toList();
		if (unavailable.isEmpty()) {
			return;
		}
		String names = String.join("、", unavailable.stream().map(DishUnavailableData.Dish::dishName).toList());
		throw new BusinessException(ErrorCode.DISH_UNAVAILABLE,
				names + "は売り切れなどのため、ご注文いただけません。カートから削除してください",
				new DishUnavailableData(unavailable));
	}

	private static OrderItem toOrderItem(CartItemRow cartItem) {
		OrderItem item = new OrderItem();
		item.setDishId(cartItem.getDishId());
		item.setDishName(cartItem.getDishName());
		item.setUnitPrice(cartItem.getPrice());
		item.setQuantity(cartItem.getQuantity());
		return item;
	}

	// 送信はすべてコミット後（技術設計書 10.3）
	private void publish(TableSession session, PlaceOrderResponse response) {
		// 同じテーブルの全端末のカートを空にし、注文を知らせる（US-05 受け入れ条件 2）
		realtimePublisher.sendToSession(session.getSessionToken(), RealtimeMessageType.CART_UPDATED,
				CartResponse.from(List.of()));
		realtimePublisher.sendToSession(session.getSessionToken(), RealtimeMessageType.ORDER_PLACED, response);

		DashboardTableResponse table = dashboardService.getTable(session.getTableId());
		if (table == null) {
			return;
		}
		OrderResponse order = response.order();
		realtimePublisher.sendToAdmin(RealtimeMessageType.ORDER_PLACED,
				new AdminOrderResponse(order.orderId(), order.orderedAt(), session.getId(), TableSessionStatus.OPEN,
						table.tableId(), table.tableName(), order.items()));
		realtimePublisher.sendToAdmin(RealtimeMessageType.TABLE_STATUS_CHANGED, table);
	}
}
