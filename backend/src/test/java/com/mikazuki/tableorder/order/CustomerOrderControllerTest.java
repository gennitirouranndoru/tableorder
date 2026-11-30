package com.mikazuki.tableorder.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.mikazuki.tableorder.MutableClock;
import com.mikazuki.tableorder.TestcontainersConfiguration;
import com.mikazuki.tableorder.cart.CartResponse;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.dashboard.DashboardTableResponse;
import com.mikazuki.tableorder.realtime.RealtimeMessage;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.session.TableSessionStatus;
import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * カート画面（SC-C-04）から呼ぶ注文確定 API（F-C-05、F-C-06、US-05、US-06、API 詳細仕様 4.9、技術設計書 5.5）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, CustomerOrderControllerTest.ClockTestConfig.class })
class CustomerOrderControllerTest {

	private static final String ORDERS = "/api/customer/orders";
	private static final String SESSION_TOKEN_HEADER = "X-Session-Token";
	/** テーブル 1 の利用中のセッション */
	private static final long SESSION_ID = 1;
	/** 2026-11-28 12:00:00.789（Asia/Tokyo）。ミリ秒は注文日時を秒にそろえることの確認に使う */
	private static final Instant NOON = Instant.parse("2026-11-28T03:00:00.789Z");

	@TestConfiguration(proxyBeanMethods = false)
	static class ClockTestConfig {

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock(NOON, ClockConfig.ZONE_ID);
		}
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private MutableClock clock;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	/** WebSocket の送信内容を確かめる。送信そのものは実際に行う */
	@MockitoSpyBean
	private SimpMessagingTemplate messagingTemplate;

	@BeforeEach
	void setUp() {
		clock.setInstant(NOON);
		jdbcTemplate.update("DELETE FROM staff_calls");
		jdbcTemplate.update("DELETE FROM order_items");
		jdbcTemplate.update("DELETE FROM orders");
		jdbcTemplate.update("DELETE FROM cart_items");
		jdbcTemplate.update("DELETE FROM table_sessions");
		jdbcTemplate.update("DELETE FROM dining_tables");
		jdbcTemplate.update("DELETE FROM dishes");
		jdbcTemplate.update("DELETE FROM categories");

		insertTable(1, "A-1");
		insertSession(SESSION_ID, 1, "OPEN");
		jdbcTemplate.update("INSERT INTO categories (id, name, sort_order) VALUES (1, 'バーガー', 1)");
		insertDish(11, "三日月バーガー", 980);
		insertDish(21, "ポテト", 350);
		insertDish(31, "コーラ", 300);
	}

	// ---------------------------------------------------------------------
	// 注文の確定（US-05 受け入れ条件 2、API 詳細仕様 4.9）
	// ---------------------------------------------------------------------

	@Test
	void カートの内容で注文を作り_201で注文内容と合計を返す() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		insertCartItem(SESSION_ID, 21, 1);

		// 合計 980×2 + 350 = 2310、税 floor(2310×10÷110) = 210
		placeOrder(SESSION_ID)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("ご注文を承りました"))
				.andExpect(jsonPath("$.data.order.orderId").value(orderIds().get(0)))
				.andExpect(jsonPath("$.data.order.orderedAt").value("2026-11-28T12:00:00+09:00"))
				.andExpect(jsonPath("$.data.order.items[*].dishId", contains(11, 21)))
				.andExpect(jsonPath("$.data.order.items[0].orderItemId").isNumber())
				.andExpect(jsonPath("$.data.order.items[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.order.items[0].unitPrice").value(980))
				.andExpect(jsonPath("$.data.order.items[0].quantity").value(2))
				.andExpect(jsonPath("$.data.order.items[0].cancelledQuantity").value(0))
				.andExpect(jsonPath("$.data.order.items[0].effectiveQuantity").value(2))
				.andExpect(jsonPath("$.data.order.items[0].amount").value(1960))
				.andExpect(jsonPath("$.data.order.items[1].amount").value(350))
				.andExpect(jsonPath("$.data.totalAmount").value(2310))
				.andExpect(jsonPath("$.data.taxAmount").value(210))
				.andExpect(jsonPath("$.data.checkoutRequested").value(false));
	}

	@Test
	void 顧客向けの注文には店舗向けの項目とセッショントークンを含めない() throws Exception {
		insertCartItem(SESSION_ID, 11, 1);

		placeOrder(SESSION_ID)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.order.sessionId").doesNotExist())
				.andExpect(jsonPath("$.data.order.sessionStatus").doesNotExist())
				.andExpect(jsonPath("$.data.order.tableId").doesNotExist())
				.andExpect(jsonPath("$.data.order.tableName").doesNotExist())
				.andExpect(jsonPath("$.data.sessionToken").doesNotExist());
	}

	@Test
	void 注文と明細をDBに保存し_カートを空にする() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		insertCartItem(SESSION_ID, 21, 1);

		placeOrder(SESSION_ID).andExpect(status().isCreated());

		assertThat(orderIds()).hasSize(1);
		assertThat(jdbcTemplate.queryForObject("SELECT session_id FROM orders", Long.class)).isEqualTo(SESSION_ID);
		assertThat(jdbcTemplate.queryForObject("SELECT ordered_at FROM orders", LocalDateTime.class))
				.isEqualTo(LocalDateTime.of(2026, 11, 28, 12, 0, 0));
		assertThat(jdbcTemplate.queryForList("""
				SELECT dish_id, dish_name, unit_price, quantity, cancelled_quantity
				FROM order_items ORDER BY id
				""")).containsExactly(
				Map.of("dish_id", 11L, "dish_name", "三日月バーガー", "unit_price", 980, "quantity", 2,
						"cancelled_quantity", 0),
				Map.of("dish_id", 21L, "dish_name", "ポテト", "unit_price", 350, "quantity", 1,
						"cancelled_quantity", 0));
		assertThat(countCartItems(SESSION_ID)).isZero();
	}

	@Test
	void 明細には注文時点の商品名と単価を保存し_後で商品を変えても変わらない() throws Exception {
		insertCartItem(SESSION_ID, 11, 1);
		// カートに入れた後に価格が変わった場合は、確定時点の値で注文する
		jdbcTemplate.update("UPDATE dishes SET name = '新三日月バーガー', price = 1000 WHERE id = 11");

		placeOrder(SESSION_ID)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.order.items[0].dishName").value("新三日月バーガー"))
				.andExpect(jsonPath("$.data.order.items[0].unitPrice").value(1000))
				.andExpect(jsonPath("$.data.totalAmount").value(1000));

		jdbcTemplate.update("UPDATE dishes SET name = '三日月バーガーDX', price = 1500 WHERE id = 11");
		assertThat(jdbcTemplate.queryForMap("SELECT dish_name, unit_price FROM order_items"))
				.isEqualTo(Map.of("dish_name", "新三日月バーガー", "unit_price", 1000));
	}

	@Test
	void 他の利用セッションのカートは注文に含めず_空にもしない() throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, "OPEN");
		insertCartItem(SESSION_ID, 11, 1);
		insertCartItem(2, 21, 3);

		placeOrder(SESSION_ID)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.order.items[*].dishId", contains(11)))
				.andExpect(jsonPath("$.data.totalAmount").value(980));
		assertThat(countCartItems(2)).isEqualTo(1);
	}

	// ---------------------------------------------------------------------
	// 追加注文と合計（US-06、F-C-06）
	// ---------------------------------------------------------------------

	@Test
	void 追加注文の合計はこのセッションの確定済み合計_取消分は含めない() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		placeOrder(SESSION_ID).andExpect(status().isCreated()).andExpect(jsonPath("$.data.totalAmount").value(1960));
		// 店舗側で 1 個取り消した
		jdbcTemplate.update("UPDATE order_items SET cancelled_quantity = 1");
		// 他のテーブルの注文は合計に含めない
		insertTable(2, "A-2");
		insertSession(2, 2, "OPEN");
		insertCartItem(2, 31, 5);
		placeOrder(2).andExpect(status().isCreated());

		clock.setInstant(NOON.plusSeconds(600));
		insertCartItem(SESSION_ID, 21, 2);

		// 980×1 + 350×2 = 1680、税 floor(1680×10÷110) = 152
		placeOrder(SESSION_ID)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.order.orderedAt").value("2026-11-28T12:10:00+09:00"))
				.andExpect(jsonPath("$.data.order.items[*].dishId", contains(21)))
				.andExpect(jsonPath("$.data.totalAmount").value(1680))
				.andExpect(jsonPath("$.data.taxAmount").value(152));
		assertThat(orderIds()).hasSize(3);
	}

	@Test
	void 会計待ちでも注文でき_会計待ちを解除する() throws Exception {
		jdbcTemplate.update("UPDATE table_sessions SET checkout_requested = TRUE WHERE id = ?", SESSION_ID);
		insertCartItem(SESSION_ID, 11, 1);

		placeOrder(SESSION_ID)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.checkoutRequested").value(false));
		assertThat(jdbcTemplate.queryForObject("SELECT checkout_requested FROM table_sessions WHERE id = ?",
				Boolean.class, SESSION_ID)).isFalse();
	}

	@Test
	void 価格0円の商品だけでも注文できる() throws Exception {
		insertDish(41, "お冷", 0);
		insertCartItem(SESSION_ID, 41, 2);

		placeOrder(SESSION_ID)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.order.items[0].amount").value(0))
				.andExpect(jsonPath("$.data.totalAmount").value(0))
				.andExpect(jsonPath("$.data.taxAmount").value(0));
	}

	// ---------------------------------------------------------------------
	// 空のカート・二重注文（US-05 受け入れ条件 3、5、技術設計書 5.5）
	// ---------------------------------------------------------------------

	@Test
	void カートが空なら注文を作らず409_CART_EMPTY() throws Exception {
		placeOrder(SESSION_ID)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CART_EMPTY"))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.data").value(nullValue()));
		assertThat(orderIds()).isEmpty();
	}

	@Test
	void 確定した直後にもう一度確定すると2回目はCART_EMPTY() throws Exception {
		insertCartItem(SESSION_ID, 11, 1);

		placeOrder(SESSION_ID).andExpect(status().isCreated());
		placeOrder(SESSION_ID).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CART_EMPTY"));

		assertThat(orderIds()).hasSize(1);
	}

	@Test
	void 同じテーブルの2台がほぼ同時に確定しても注文は1件だけ() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		insertCartItem(SESSION_ID, 21, 1);

		List<Integer> statuses = placeOrdersConcurrently(SESSION_ID, 2);

		assertThat(statuses).containsExactlyInAnyOrder(201, 409);
		assertThat(orderIds()).hasSize(1);
		assertThat(jdbcTemplate.queryForObject("SELECT SUM(quantity) FROM order_items", Integer.class)).isEqualTo(3);
		assertThat(countCartItems(SESSION_ID)).isZero();
	}

	@Test
	void 同じテーブルの5台が同時に確定しても注文は1件だけ() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);

		List<Integer> statuses = placeOrdersConcurrently(SESSION_ID, 5);

		assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
		assertThat(statuses).filteredOn(status -> status == 409).hasSize(4);
		assertThat(orderIds()).hasSize(1);
	}

	// ---------------------------------------------------------------------
	// 売り切れ（US-05 受け入れ条件 4）
	// ---------------------------------------------------------------------

	@Test
	void カートに入れた後で売り切れになった商品があれば注文せず_該当商品を返す() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		insertCartItem(SESSION_ID, 21, 1);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 21");
		clearInvocations(messagingTemplate);

		placeOrder(SESSION_ID)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISH_UNAVAILABLE"))
				.andExpect(jsonPath("$.message", containsString("ポテト")))
				.andExpect(jsonPath("$.data.dishes", hasSize(1)))
				.andExpect(jsonPath("$.data.dishes[0].dishId").value(21))
				.andExpect(jsonPath("$.data.dishes[0].dishName").value("ポテト"))
				.andExpect(jsonPath("$.data.dishes[0].soldOut").value(true))
				.andExpect(jsonPath("$.data.dishes[0].visible").value(true))
				.andExpect(jsonPath("$.data.dishes[0].deleted").value(false));

		// 注文は作らず、カートもそのまま残す
		assertThat(orderIds()).isEmpty();
		assertThat(jdbcTemplate.queryForList("SELECT dish_id FROM order_items")).isEmpty();
		assertThat(countCartItems(SESSION_ID)).isEqualTo(2);
		verifyNoMessageSent();
	}

	@Test
	void 売り切れ_非表示_削除済みの商品はすべて返す() throws Exception {
		insertDish(41, "シェイク", 450);
		insertCartItem(SESSION_ID, 11, 1);
		insertCartItem(SESSION_ID, 21, 1);
		insertCartItem(SESSION_ID, 31, 1);
		insertCartItem(SESSION_ID, 41, 1);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE WHERE id = 21");
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 31");

		placeOrder(SESSION_ID)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISH_UNAVAILABLE"))
				.andExpect(jsonPath("$.data.dishes[*].dishId", contains(11, 21, 31)))
				.andExpect(jsonPath("$.data.dishes[0].soldOut").value(true))
				.andExpect(jsonPath("$.data.dishes[1].visible").value(false))
				.andExpect(jsonPath("$.data.dishes[2].deleted").value(true));
		assertThat(orderIds()).isEmpty();
		assertThat(countCartItems(SESSION_ID)).isEqualTo(4);
	}

	@Test
	void 売り切れの商品をカートから削除すれば注文できる() throws Exception {
		insertCartItem(SESSION_ID, 11, 1);
		insertCartItem(SESSION_ID, 21, 1);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 21");
		placeOrder(SESSION_ID).andExpect(status().isConflict());

		jdbcTemplate.update("DELETE FROM cart_items WHERE dish_id = 21");

		placeOrder(SESSION_ID)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.order.items[*].dishId", contains(11)));
	}

	// ---------------------------------------------------------------------
	// 他の端末と店舗への通知（US-05 受け入れ条件 2、技術設計書 10.3、API 詳細仕様 6）
	// ---------------------------------------------------------------------

	@Test
	void 同じ利用セッションのトピックに空のカートと注文内容を送る() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		clearInvocations(messagingTemplate);

		placeOrder(SESSION_ID).andExpect(status().isCreated());

		List<RealtimeMessage> messages = sentMessages("/topic/sessions/" + sessionToken(SESSION_ID));
		assertThat(messages).extracting(RealtimeMessage::type)
				.containsExactly(RealtimeMessageType.CART_UPDATED, RealtimeMessageType.ORDER_PLACED);

		CartResponse cart = (CartResponse) messages.get(0).data();
		assertThat(cart.items()).isEmpty();
		assertThat(cart.totalAmount()).isZero();
		assertThat(cart.taxAmount()).isZero();

		// ORDER_PLACED（顧客）は API の data と同じ
		PlaceOrderResponse placed = (PlaceOrderResponse) messages.get(1).data();
		assertThat(placed.order().orderId()).isEqualTo(orderIds().get(0));
		assertThat(placed.order().orderedAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T12:00:00+09:00"));
		assertThat(placed.order().items()).extracting(OrderItemResponse::dishId).containsExactly(11L);
		assertThat(placed.totalAmount()).isEqualTo(1960);
		assertThat(placed.taxAmount()).isEqualTo(178);
		assertThat(placed.checkoutRequested()).isFalse();
	}

	@Test
	void 店舗のトピックに注文とテーブルの状況を送る() throws Exception {
		jdbcTemplate.update("UPDATE table_sessions SET checkout_requested = TRUE WHERE id = ?", SESSION_ID);
		insertCartItem(SESSION_ID, 11, 2);
		clearInvocations(messagingTemplate);

		placeOrder(SESSION_ID).andExpect(status().isCreated());

		List<RealtimeMessage> messages = sentMessages("/topic/admin");
		assertThat(messages).extracting(RealtimeMessage::type)
				.containsExactly(RealtimeMessageType.ORDER_PLACED, RealtimeMessageType.TABLE_STATUS_CHANGED);

		AdminOrderResponse order = (AdminOrderResponse) messages.get(0).data();
		assertThat(order.orderId()).isEqualTo(orderIds().get(0));
		assertThat(order.orderedAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T12:00:00+09:00"));
		assertThat(order.sessionId()).isEqualTo(SESSION_ID);
		assertThat(order.sessionStatus()).isEqualTo(TableSessionStatus.OPEN);
		assertThat(order.tableId()).isEqualTo(1);
		assertThat(order.tableName()).isEqualTo("A-1");
		assertThat(order.items()).extracting(OrderItemResponse::amount).containsExactly(1960);

		// 注文で会計待ちが解除され、合計金額が増えた状況を送る
		DashboardTableResponse table = (DashboardTableResponse) messages.get(1).data();
		assertThat(table.tableId()).isEqualTo(1);
		assertThat(table.displayStatus()).isEqualTo(TableDisplayStatus.IN_USE);
		assertThat(table.checkoutRequested()).isFalse();
		assertThat(table.sessionId()).isEqualTo(SESSION_ID);
		assertThat(table.totalAmount()).isEqualTo(1960);
	}

	@Test
	void 他のテーブルのトピックには送らない() throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, "OPEN");
		insertCartItem(SESSION_ID, 11, 1);
		clearInvocations(messagingTemplate);

		placeOrder(SESSION_ID).andExpect(status().isCreated());

		verify(messagingTemplate, never()).convertAndSend(eq("/topic/sessions/" + sessionToken(2)), any(Object.class));
	}

	@Test
	void 注文できなかったときは送らない() throws Exception {
		clearInvocations(messagingTemplate);

		placeOrder(SESSION_ID).andExpect(status().isConflict());

		verifyNoMessageSent();
	}

	// ---------------------------------------------------------------------
	// セッショントークン（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@Test
	void セッショントークンが無ければ401で注文しない() throws Exception {
		insertCartItem(SESSION_ID, 11, 1);

		mockMvc.perform(post(ORDERS))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		assertThat(orderIds()).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "unknown-session-token0", " ", "token00000000000000001" })
	void 存在しないセッショントークンなら401で注文しない(String token) throws Exception {
		insertCartItem(SESSION_ID, 11, 1);

		placeOrder(token).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		assertThat(orderIds()).isEmpty();
		assertThat(countCartItems(SESSION_ID)).isEqualTo(1);
	}

	@ParameterizedTest
	@ValueSource(strings = { "PAID", "FORCE_CLOSED" })
	void 終了した利用セッションなら410で注文せず_送らない(String sessionStatus) throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, sessionStatus);
		insertCartItem(2, 11, 1);
		clearInvocations(messagingTemplate);

		placeOrder(2).andExpect(status().isGone()).andExpect(jsonPath("$.code").value("SESSION_CLOSED"));

		assertThat(orderIds()).isEmpty();
		assertThat(countCartItems(2)).isEqualTo(1);
		verifyNoMessageSent();
	}

	@Test
	void 店舗のログインやCSRFトークンが無くても注文できる() throws Exception {
		insertCartItem(SESSION_ID, 11, 1);

		placeOrder(SESSION_ID).andExpect(status().isCreated());
	}

	// ---------------------------------------------------------------------
	// テストデータ
	// ---------------------------------------------------------------------

	/** 同じ利用セッションから count 台で同時に注文を確定し、各 HTTP ステータスを返す */
	private List<Integer> placeOrdersConcurrently(long sessionId, int count) throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(count);
		try {
			CountDownLatch ready = new CountDownLatch(count);
			CountDownLatch start = new CountDownLatch(1);
			List<Future<Integer>> futures = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				Callable<Integer> task = () -> {
					ready.countDown();
					start.await();
					MvcResult result = placeOrder(sessionId).andReturn();
					return result.getResponse().getStatus();
				};
				futures.add(executor.submit(task));
			}
			ready.await(10, TimeUnit.SECONDS);
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> future : futures) {
				statuses.add(future.get(30, TimeUnit.SECONDS));
			}
			return statuses;
		} finally {
			executor.shutdownNow();
		}
	}

	/** 指定したトピックに送ったメッセージ（送った順） */
	private List<RealtimeMessage> sentMessages(String destination) {
		ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
		verify(messagingTemplate, atLeast(0)).convertAndSend(eq(destination), payload.capture());
		return payload.getAllValues().stream().map(RealtimeMessage.class::cast).toList();
	}

	private void verifyNoMessageSent() {
		verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
	}

	private ResultActions placeOrder(long sessionId) throws Exception {
		return placeOrder(sessionToken(sessionId));
	}

	private ResultActions placeOrder(String token) throws Exception {
		return mockMvc.perform(post(ORDERS).header(SESSION_TOKEN_HEADER, token));
	}

	private List<Long> orderIds() {
		return jdbcTemplate.queryForList("SELECT id FROM orders ORDER BY id", Long.class);
	}

	private int countCartItems(long sessionId) {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cart_items WHERE session_id = ?", Integer.class,
				sessionId);
	}

	private void insertTable(long id, String name) {
		jdbcTemplate.update("INSERT INTO dining_tables (id, name, table_token, deleted) VALUES (?, ?, ?, FALSE)",
				id, name, String.format("token%017d", id));
	}

	private void insertSession(long id, long tableId, String sessionStatus) {
		boolean open = "OPEN".equals(sessionStatus);
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, 2, ?, FALSE, '2026-11-28 11:00:00', ?)
				""", id, sessionToken(id), tableId, sessionStatus, open ? null : "2026-11-28 11:30:00");
	}

	/** セッショントークンは 22 文字 */
	private static String sessionToken(long id) {
		return String.format("session%015d", id);
	}

	private void insertDish(long id, String name, int price) {
		jdbcTemplate.update("""
				INSERT INTO dishes (id, category_id, name, price, sort_order)
				VALUES (?, 1, ?, ?, 1)
				""", id, name, price);
	}

	private void insertCartItem(long sessionId, long dishId, int quantity) {
		jdbcTemplate.update("INSERT INTO cart_items (session_id, dish_id, quantity) VALUES (?, ?, ?)",
				sessionId, dishId, quantity);
	}
}
