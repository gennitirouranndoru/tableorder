package com.mikazuki.tableorder.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.mikazuki.tableorder.MutableClock;
import com.mikazuki.tableorder.TestcontainersConfiguration;
import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.dashboard.DashboardTableResponse;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.table.TableDisplayStatus;

import jakarta.servlet.http.Cookie;

/**
 * 当日の注文一覧（US-13、API 詳細仕様 5.6、2.5）と注文明細の取消（US-14、API 詳細仕様 5.7）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, AdminOrderControllerTest.ClockTestConfig.class })
class AdminOrderControllerTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";
	private static final String CSRF_COOKIE = "XSRF-TOKEN";
	private static final String CSRF_HEADER = "X-XSRF-TOKEN";
	/** 2026-11-28 12:00（Asia/Tokyo） */
	private static final Instant NOON = Instant.parse("2026-11-28T03:00:00Z");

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

	@Autowired
	private OrderService orderService;

	@MockitoSpyBean
	private RealtimePublisher realtimePublisher;

	private MockHttpSession session;
	private Cookie csrfCookie;

	@BeforeEach
	void setUp() throws Exception {
		clock.setInstant(NOON);
		jdbcTemplate.update("DELETE FROM staff_calls");
		jdbcTemplate.update("DELETE FROM order_items");
		jdbcTemplate.update("DELETE FROM orders");
		jdbcTemplate.update("DELETE FROM cart_items");
		jdbcTemplate.update("DELETE FROM table_sessions");
		jdbcTemplate.update("DELETE FROM dining_tables");
		jdbcTemplate.update("DELETE FROM dishes");
		jdbcTemplate.update("DELETE FROM categories");
		jdbcTemplate.update(
				"UPDATE admin_account SET failed_login_count = 0, locked_until = NULL, lock_count = 0 WHERE id = 1");
		login();
	}

	// ---------------------------------------------------------------------
	// 当日の注文一覧（API 詳細仕様 5.6）
	// ---------------------------------------------------------------------

	@Test
	void 未ログインでは注文一覧を取得できない() throws Exception {
		mockMvc.perform(get("/api/admin/orders"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void 注文が無いときは空の配列を返す() throws Exception {
		mockMvc.perform(get("/api/admin/orders").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("OK"))
				.andExpect(jsonPath("$.data.orders", hasSize(0)));
	}

	@Test
	void 注文をテーブル名と注文時刻と明細付きで返す() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertSession(30, 1, "OPEN");
		insertOrder(501, 30, "2026-11-28 11:42:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 2, 0);

		mockMvc.perform(get("/api/admin/orders").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.orders", hasSize(1)))
				.andExpect(jsonPath("$.data.orders[0].orderId").value(501))
				.andExpect(jsonPath("$.data.orders[0].orderedAt").value("2026-11-28T11:42:00+09:00"))
				.andExpect(jsonPath("$.data.orders[0].sessionId").value(30))
				.andExpect(jsonPath("$.data.orders[0].sessionStatus").value("OPEN"))
				.andExpect(jsonPath("$.data.orders[0].tableId").value(1))
				.andExpect(jsonPath("$.data.orders[0].tableName").value("A-1"))
				.andExpect(jsonPath("$.data.orders[0].items", hasSize(1)))
				.andExpect(jsonPath("$.data.orders[0].items[0].orderItemId").value(9001))
				.andExpect(jsonPath("$.data.orders[0].items[0].dishId").value(11))
				.andExpect(jsonPath("$.data.orders[0].items[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.orders[0].items[0].unitPrice").value(980))
				.andExpect(jsonPath("$.data.orders[0].items[0].quantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[0].cancelledQuantity").value(0))
				.andExpect(jsonPath("$.data.orders[0].items[0].effectiveQuantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[0].amount").value(1960));
	}

	@Test
	void 取り消した数量は有効数量と金額から除く() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertDish(12, "ポテト", 380);
		insertTable(1, "A-1");
		insertSession(30, 1, "OPEN");
		insertOrder(501, 30, "2026-11-28 11:42:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 3, 1);
		insertOrderItem(9002, 501, 12, "ポテト", 380, 1, 1);

		mockMvc.perform(get("/api/admin/orders").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items", hasSize(2)))
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9001)].quantity").value(3))
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9001)].cancelledQuantity").value(1))
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9001)].effectiveQuantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9001)].amount").value(1960))
				// すべて取り消した明細も一覧には残す
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9002)].cancelledQuantity").value(1))
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9002)].effectiveQuantity").value(0))
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9002)].amount").value(0));
	}

	@Test
	void 明細の商品名と単価は注文時点の値を返す() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertSession(30, 1, "OPEN");
		insertOrder(501, 30, "2026-11-28 11:42:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 1, 0);
		// 注文の後で商品マスタを変更する
		jdbcTemplate.update("UPDATE dishes SET name = '新・三日月バーガー', price = 1080 WHERE id = 11");

		mockMvc.perform(get("/api/admin/orders").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.orders[0].items[0].unitPrice").value(980))
				.andExpect(jsonPath("$.data.orders[0].items[0].amount").value(980));
	}

	@Test
	void 注文を新しい順に並べる() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		insertSession(30, 1, "OPEN");
		insertSession(31, 2, "OPEN");
		insertOrder(501, 30, "2026-11-28 11:00:00");
		insertOrder(502, 31, "2026-11-28 11:30:00");
		insertOrder(503, 30, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9002, 502, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9003, 503, 11, "三日月バーガー", 980, 1, 0);

		mockMvc.perform(get("/api/admin/orders").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains(502, 503, 501)))
				.andExpect(jsonPath("$.data.orders[0].tableName").value("A-2"))
				.andExpect(jsonPath("$.data.orders[0].items[0].orderItemId").value(9002))
				.andExpect(jsonPath("$.data.orders[1].items[0].orderItemId").value(9003))
				.andExpect(jsonPath("$.data.orders[2].items[0].orderItemId").value(9001));
	}

	@Test
	void 当日0時以上翌日0時未満の注文だけを返す() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertSession(30, 1, "OPEN");
		insertOrder(501, 30, "2026-11-27 23:59:59");
		insertOrder(502, 30, "2026-11-28 00:00:00");
		insertOrder(503, 30, "2026-11-28 23:59:59");
		insertOrder(504, 30, "2026-11-29 00:00:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9002, 502, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9003, 503, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9004, 504, 11, "三日月バーガー", 980, 1, 0);

		mockMvc.perform(get("/api/admin/orders").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains(503, 502)));
	}

	@Test
	void 当日はAsiaTokyoの日付で判定する() throws Exception {
		// 2026-11-28 00:30（Asia/Tokyo）。UTC ではまだ 11-27
		clock.setInstant(Instant.parse("2026-11-27T15:30:00Z"));
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertSession(30, 1, "OPEN");
		insertOrder(501, 30, "2026-11-27 23:50:00");
		insertOrder(502, 30, "2026-11-28 00:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9002, 502, 11, "三日月バーガー", 980, 1, 0);

		mockMvc.perform(get("/api/admin/orders").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains(502)));
	}

	@Test
	void 会計済みや強制クローズしたセッションの注文も状態付きで返す() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		insertTable(3, "A-3");
		insertSession(30, 1, "PAID");
		insertSession(31, 2, "FORCE_CLOSED");
		insertSession(32, 3, "OPEN");
		insertOrder(501, 30, "2026-11-28 10:00:00");
		insertOrder(502, 31, "2026-11-28 10:10:00");
		insertOrder(503, 32, "2026-11-28 10:20:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9002, 502, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9003, 503, 11, "三日月バーガー", 980, 1, 0);

		mockMvc.perform(get("/api/admin/orders").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders", hasSize(3)))
				.andExpect(jsonPath("$.data.orders[0].sessionStatus").value("OPEN"))
				.andExpect(jsonPath("$.data.orders[1].sessionStatus").value("FORCE_CLOSED"))
				.andExpect(jsonPath("$.data.orders[2].sessionStatus").value("PAID"));
	}

	// ---------------------------------------------------------------------
	// 注文明細の取消（API 詳細仕様 5.7）
	// ---------------------------------------------------------------------

	@Test
	void 未ログインでは取り消せない() throws Exception {
		insertSingleItemOrder("OPEN", 1, 0);

		mockMvc.perform(post("/api/admin/order-items/9001/cancel")
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"quantity\":1}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		assertThat(cancelledQuantity(9001)).isZero();
	}

	@Test
	void CSRFトークンが無いと取り消せない() throws Exception {
		insertSingleItemOrder("OPEN", 1, 0);

		mockMvc.perform(post("/api/admin/order-items/9001/cancel")
				.session(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"quantity\":1}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(cancelledQuantity(9001)).isZero();
	}

	@Test
	void 明細を取り消すと合計金額から除外される() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertDish(12, "ポテト", 380);
		insertTable(1, "A-1");
		insertSession(30, 1, "OPEN");
		insertOrder(501, 30, "2026-11-28 11:00:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9002, 501, 12, "ポテト", 380, 2, 0);

		cancel(9001, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("注文を取り消しました"))
				.andExpect(jsonPath("$.data.orderItemId").value(9001))
				.andExpect(jsonPath("$.data.orderId").value(501))
				.andExpect(jsonPath("$.data.sessionId").value(30))
				.andExpect(jsonPath("$.data.cancelledQuantity").value(1))
				.andExpect(jsonPath("$.data.effectiveQuantity").value(0))
				.andExpect(jsonPath("$.data.amount").value(0))
				// 残りは 380 × 2 = 760。内消費税額は floor(760 × 10 ÷ 110) = 69
				.andExpect(jsonPath("$.data.totalAmount").value(760))
				.andExpect(jsonPath("$.data.taxAmount").value(69));

		assertThat(cancelledQuantity(9001)).isEqualTo(1);
		assertThat(cancelledQuantity(9002)).isZero();
	}

	@Test
	void 数量が2以上の明細は指定した数量だけ取り消す() throws Exception {
		insertSingleItemOrder("OPEN", 3, 0);

		cancel(9001, 2)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.cancelledQuantity").value(2))
				.andExpect(jsonPath("$.data.effectiveQuantity").value(1))
				.andExpect(jsonPath("$.data.amount").value(980))
				.andExpect(jsonPath("$.data.totalAmount").value(980))
				.andExpect(jsonPath("$.data.taxAmount").value(89));

		assertThat(cancelledQuantity(9001)).isEqualTo(2);
	}

	@Test
	void 取消を繰り返すと取消数量に足していく() throws Exception {
		insertSingleItemOrder("OPEN", 3, 0);

		cancel(9001, 1).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.cancelledQuantity").value(1));
		cancel(9001, 2).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.cancelledQuantity").value(3))
				.andExpect(jsonPath("$.data.effectiveQuantity").value(0))
				.andExpect(jsonPath("$.data.amount").value(0))
				.andExpect(jsonPath("$.data.totalAmount").value(0))
				.andExpect(jsonPath("$.data.taxAmount").value(0));

		assertThat(cancelledQuantity(9001)).isEqualTo(3);
	}

	@Test
	void 合計金額は同じセッションの他の注文を含め他のセッションの注文を含めない() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertDish(12, "ポテト", 380);
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		insertSession(30, 1, "OPEN");
		insertSession(31, 2, "OPEN");
		insertOrder(501, 30, "2026-11-28 11:00:00");
		insertOrder(502, 30, "2026-11-28 11:20:00");
		insertOrder(503, 31, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 2, 0);
		insertOrderItem(9002, 502, 12, "ポテト", 380, 3, 1);
		insertOrderItem(9003, 503, 11, "三日月バーガー", 980, 5, 0);
		// カートは合計に含めない
		jdbcTemplate.update("INSERT INTO cart_items (session_id, dish_id, quantity) VALUES (30, 11, 4)");

		// 980 × (2 − 1) + 380 × (3 − 1) = 1740。内消費税額は floor(1740 × 10 ÷ 110) = 158
		cancel(9001, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.amount").value(980))
				.andExpect(jsonPath("$.data.totalAmount").value(1740))
				.andExpect(jsonPath("$.data.taxAmount").value(158));
	}

	@Test
	void 取消は注文一覧に反映される() throws Exception {
		insertSingleItemOrder("OPEN", 2, 0);

		cancel(9001, 1).andExpect(status().isOk());

		mockMvc.perform(get("/api/admin/orders").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items[0].cancelledQuantity").value(1))
				.andExpect(jsonPath("$.data.orders[0].items[0].effectiveQuantity").value(1))
				.andExpect(jsonPath("$.data.orders[0].items[0].amount").value(980));
	}

	@Test
	void 有効数量を超える数量は取り消せない() throws Exception {
		insertSingleItemOrder("OPEN", 3, 1);

		cancel(9001, 3)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("quantity"));

		assertThat(cancelledQuantity(9001)).isEqualTo(1);
		verifyNothingPublished();
	}

	@Test
	void 有効数量と同じ数量なら取り消せる() throws Exception {
		insertSingleItemOrder("OPEN", 3, 1);

		cancel(9001, 2)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.cancelledQuantity").value(3))
				.andExpect(jsonPath("$.data.effectiveQuantity").value(0));
	}

	@Test
	void すべて取り消した明細はさらに取り消せない() throws Exception {
		insertSingleItemOrder("OPEN", 2, 2);

		cancel(9001, 1)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("quantity"));

		assertThat(cancelledQuantity(9001)).isEqualTo(2);
	}

	@Test
	void 取り消す数量が0なら入力エラー() throws Exception {
		insertSingleItemOrder("OPEN", 2, 0);

		cancelWithBody(9001, "{\"quantity\":0}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("quantity"));

		assertThat(cancelledQuantity(9001)).isZero();
	}

	@Test
	void 取り消す数量が負なら入力エラー() throws Exception {
		insertSingleItemOrder("OPEN", 2, 0);

		cancelWithBody(9001, "{\"quantity\":-1}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("quantity"));

		assertThat(cancelledQuantity(9001)).isZero();
	}

	@Test
	void 取り消す数量が無ければ入力エラー() throws Exception {
		insertSingleItemOrder("OPEN", 2, 0);

		cancelWithBody(9001, "{}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("quantity"));

		cancelWithBody(9001, "{\"quantity\":null}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("quantity"));

		assertThat(cancelledQuantity(9001)).isZero();
	}

	@Test
	void 取り消す数量が整数でなければ入力エラー() throws Exception {
		insertSingleItemOrder("OPEN", 2, 0);

		cancelWithBody(9001, "{\"quantity\":\"abc\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		cancelWithBody(9001, "{\"quantity\":1.5}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		assertThat(cancelledQuantity(9001)).isZero();
	}

	@Test
	void ボディが無ければ入力エラー() throws Exception {
		insertSingleItemOrder("OPEN", 2, 0);

		mockMvc.perform(post("/api/admin/order-items/9001/cancel")
				.session(session)
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue())
				.contentType(MediaType.APPLICATION_JSON))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		assertThat(cancelledQuantity(9001)).isZero();
	}

	@Test
	void 存在しない明細は取り消せない() throws Exception {
		insertSingleItemOrder("OPEN", 2, 0);

		cancel(99999, 1)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.data").doesNotExist());

		verifyNothingPublished();
	}

	@Test
	void 明細IDが数値でなければ入力エラー() throws Exception {
		cancelWithBody("abc", "{\"quantity\":1}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void 会計済みのセッションの明細は取り消せない() throws Exception {
		insertSingleItemOrder("PAID", 2, 0);

		cancel(9001, 1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_CLOSED"));

		assertThat(cancelledQuantity(9001)).isZero();
		verifyNothingPublished();
	}

	@Test
	void 強制クローズしたセッションの明細は取り消せない() throws Exception {
		insertSingleItemOrder("FORCE_CLOSED", 2, 0);

		cancel(9001, 1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_CLOSED"));

		assertThat(cancelledQuantity(9001)).isZero();
		verifyNothingPublished();
	}

	@Test
	void 会計待ちのセッションの明細は取り消せる() throws Exception {
		insertSingleItemOrder("OPEN", 2, 0);
		jdbcTemplate.update("UPDATE table_sessions SET checkout_requested = TRUE WHERE id = 30");

		cancel(9001, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.cancelledQuantity").value(1));
	}

	// ---------------------------------------------------------------------
	// 取消の通知（技術設計書 10.3、API 詳細仕様 6）
	// ---------------------------------------------------------------------

	@Test
	void 取り消すと顧客端末に取り消した明細を通知する() throws Exception {
		insertSingleItemOrder("OPEN", 3, 0);

		cancel(9001, 1).andExpect(status().isOk());

		ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
		verify(realtimePublisher).sendToSession(eq(sessionToken(30)), eq(RealtimeMessageType.ORDER_ITEM_CANCELLED),
				data.capture());
		// data は API 詳細仕様 5.7 の data と同じ
		assertThat(data.getValue()).isEqualTo(
				new CancelOrderItemResponse(9001, 501, 30, 1, 2, 1960, 1960, 178));
	}

	@Test
	void 取り消すと店舗側にテーブルの合計金額の変化を通知する() throws Exception {
		insertSingleItemOrder("OPEN", 3, 0);

		cancel(9001, 1).andExpect(status().isOk());

		ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
		verify(realtimePublisher).sendToAdmin(eq(RealtimeMessageType.TABLE_STATUS_CHANGED), data.capture());
		assertThat(data.getValue()).isInstanceOf(DashboardTableResponse.class);
		DashboardTableResponse table = (DashboardTableResponse) data.getValue();
		assertThat(table.tableId()).isEqualTo(1);
		assertThat(table.tableName()).isEqualTo("A-1");
		assertThat(table.displayStatus()).isEqualTo(TableDisplayStatus.IN_USE);
		assertThat(table.sessionId()).isEqualTo(30);
		// 取消後の合計金額 980 × 2
		assertThat(table.totalAmount()).isEqualTo(1960);
	}

	// ---------------------------------------------------------------------
	// 同時実行
	// ---------------------------------------------------------------------

	@Test
	void 同じ明細を同時に取り消しても有効数量を超えて取り消さない() throws Exception {
		insertSingleItemOrder("OPEN", 1, 0);

		int threads = 4;
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<ErrorCode>> futures = new ArrayList<>();
		try {
			for (int i = 0; i < threads; i++) {
				Callable<ErrorCode> task = () -> {
					start.await();
					try {
						orderService.cancelOrderItem(9001, 1);
						return null;
					} catch (BusinessException e) {
						return e.getErrorCode();
					}
				};
				futures.add(executor.submit(task));
			}
			start.countDown();

			List<ErrorCode> results = new ArrayList<>();
			for (Future<ErrorCode> future : futures) {
				results.add(future.get(30, TimeUnit.SECONDS));
			}
			assertThat(results).filteredOn(code -> code == null).hasSize(1);
			assertThat(results).filteredOn(code -> code != null)
					.hasSize(threads - 1)
					.containsOnly(ErrorCode.VALIDATION_ERROR);
		} finally {
			executor.shutdownNow();
		}

		assertThat(cancelledQuantity(9001)).isEqualTo(1);
	}

	// ---------------------------------------------------------------------
	// テストデータ
	// ---------------------------------------------------------------------

	/** テーブル A-1、セッション 30、注文 501、明細 9001（三日月バーガー 980 円）を 1 件ずつ作る */
	private void insertSingleItemOrder(String sessionStatus, int quantity, int cancelledQuantity) {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertSession(30, 1, sessionStatus);
		insertOrder(501, 30, "2026-11-28 11:00:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, quantity, cancelledQuantity);
	}

	private void insertTable(long id, String name) {
		// テーブルトークンは 22 文字
		String token = String.format("token%017d", id);
		jdbcTemplate.update("INSERT INTO dining_tables (id, name, table_token, deleted) VALUES (?, ?, ?, FALSE)",
				id, name, token);
	}

	private void insertDish(long id, String name, int price) {
		jdbcTemplate.update("INSERT IGNORE INTO categories (id, name, sort_order) VALUES (1, 'バーガー', 1)");
		jdbcTemplate.update(
				"INSERT INTO dishes (id, category_id, name, price, sort_order) VALUES (?, 1, ?, ?, ?)",
				id, name, price, id);
	}

	private void insertSession(long id, long tableId, String status) {
		String closedAt = "OPEN".equals(status) ? null : "2026-11-28 11:50:00";
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, 2, ?, FALSE, '2026-11-27 23:00:00', ?)
				""", id, sessionToken(id), tableId, status, closedAt);
	}

	private static String sessionToken(long id) {
		return String.format("session%015d", id);
	}

	private void insertOrder(long id, long sessionId, String orderedAt) {
		jdbcTemplate.update("INSERT INTO orders (id, session_id, ordered_at) VALUES (?, ?, ?)",
				id, sessionId, orderedAt);
	}

	private void insertOrderItem(long id, long orderId, long dishId, String dishName, int unitPrice, int quantity,
			int cancelledQuantity) {
		jdbcTemplate.update("""
				INSERT INTO order_items (id, order_id, dish_id, dish_name, unit_price, quantity, cancelled_quantity)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				""", id, orderId, dishId, dishName, unitPrice, quantity, cancelledQuantity);
	}

	private int cancelledQuantity(long orderItemId) {
		return jdbcTemplate.queryForObject("SELECT cancelled_quantity FROM order_items WHERE id = ?", Integer.class,
				orderItemId);
	}

	private void verifyNothingPublished() {
		verify(realtimePublisher, never()).sendToSession(anyString(), any(), any());
		verify(realtimePublisher, never()).sendToAdmin(any(), any());
	}

	private ResultActions cancel(long orderItemId, int quantity) throws Exception {
		return cancelWithBody(String.valueOf(orderItemId), "{\"quantity\":" + quantity + "}");
	}

	private ResultActions cancelWithBody(long orderItemId, String body) throws Exception {
		return cancelWithBody(String.valueOf(orderItemId), body);
	}

	private ResultActions cancelWithBody(String orderItemId, String body) throws Exception {
		return mockMvc.perform(post("/api/admin/order-items/" + orderItemId + "/cancel")
				.session(session)
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue())
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	// 画面と同じ手順でログインする（CSRF の Cookie を受け取り、ヘッダーに付けて送る）
	private void login() throws Exception {
		Cookie initialCsrfCookie = mockMvc.perform(get("/api/admin/auth/me")).andReturn().getResponse()
				.getCookie(CSRF_COOKIE);
		MvcResult result = mockMvc.perform(post("/api/admin/auth/login")
				.cookie(initialCsrfCookie)
				.header(CSRF_HEADER, initialCsrfCookie.getValue())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + INITIAL_PASSWORD + "\"}"))
				.andExpect(status().isOk())
				.andReturn();
		session = (MockHttpSession) result.getRequest().getSession(false);
		// ログインで CSRF トークンが作り直されるため、ログインのレスポンスで受け取った値を使う
		csrfCookie = result.getResponse().getCookie(CSRF_COOKIE);
	}
}
