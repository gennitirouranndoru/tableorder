package com.mikazuki.tableorder.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.OffsetDateTime;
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
import com.mikazuki.tableorder.order.OrderService;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.table.TableDisplayStatus;

import jakarta.servlet.http.Cookie;

/**
 * テーブル詳細・会計画面（SC-S-04）で使う利用セッションの API。
 * 明細の取得（US-16、US-26、API 詳細仕様 5.8）、会計（US-16、5.9）、強制クローズ（US-17、5.10）、
 * 直前の利用の再開（US-18、5.11）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, AdminSessionControllerTest.ClockTestConfig.class })
class AdminSessionControllerTest {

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
	private AdminSessionService adminSessionService;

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
	// 利用セッションの明細（API 詳細仕様 5.8）
	// ---------------------------------------------------------------------

	@Test
	void 未ログインでは明細を取得できない() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		mockMvc.perform(get("/api/admin/sessions/30"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void 存在しないセッションはNOT_FOUND() throws Exception {
		getDetail(99999)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.data").doesNotExist());
	}

	@Test
	void セッションIDが数値でなければ入力エラー() throws Exception {
		mockMvc.perform(get("/api/admin/sessions/abc").session(session))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void 利用中のセッションの基本情報を返す() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 3, false);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("OK"))
				.andExpect(jsonPath("$.data.sessionId").value(30))
				.andExpect(jsonPath("$.data.tableId").value(1))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.storeName").value("三日月ハンバーガー"))
				.andExpect(jsonPath("$.data.guestCount").value(3))
				.andExpect(jsonPath("$.data.status").value("OPEN"))
				.andExpect(jsonPath("$.data.displayStatus").value("IN_USE"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.startedAt").value("2026-11-28T11:00:00+09:00"))
				.andExpect(jsonPath("$.data.closedAt").isEmpty())
				.andExpect(jsonPath("$.data.canReopen").value(false));
	}

	@Test
	void 会計待ちのセッションは表示状態が会計待ちになる() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, true);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("OPEN"))
				.andExpect(jsonPath("$.data.displayStatus").value("CHECKOUT_REQUESTED"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(true))
				.andExpect(jsonPath("$.data.canReopen").value(false));
	}

	@Test
	void 注文が無いときは空の配列と合計0円を返す() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders", hasSize(0)))
				.andExpect(jsonPath("$.data.totalAmount").value(0))
				.andExpect(jsonPath("$.data.taxAmount").value(0));
	}

	@Test
	void 注文を顧客向けの形式で明細付きで返す() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		insertOrder(501, 30, "2026-11-28 11:42:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 2, 0);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders", hasSize(1)))
				.andExpect(jsonPath("$.data.orders[0].orderId").value(501))
				.andExpect(jsonPath("$.data.orders[0].orderedAt").value("2026-11-28T11:42:00+09:00"))
				// 顧客向けの形式には店舗向けの項目を含めない（API 詳細仕様 2.5）
				.andExpect(jsonPath("$.data.orders[0].sessionId").doesNotExist())
				.andExpect(jsonPath("$.data.orders[0].sessionStatus").doesNotExist())
				.andExpect(jsonPath("$.data.orders[0].tableId").doesNotExist())
				.andExpect(jsonPath("$.data.orders[0].tableName").doesNotExist())
				.andExpect(jsonPath("$.data.orders[0].items", hasSize(1)))
				.andExpect(jsonPath("$.data.orders[0].items[0].orderItemId").value(9001))
				.andExpect(jsonPath("$.data.orders[0].items[0].dishId").value(11))
				.andExpect(jsonPath("$.data.orders[0].items[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.orders[0].items[0].unitPrice").value(980))
				.andExpect(jsonPath("$.data.orders[0].items[0].quantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[0].cancelledQuantity").value(0))
				.andExpect(jsonPath("$.data.orders[0].items[0].effectiveQuantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[0].amount").value(1960))
				.andExpect(jsonPath("$.data.totalAmount").value(1960))
				// floor(1960 × 10 ÷ 110) = 178
				.andExpect(jsonPath("$.data.taxAmount").value(178));
	}

	@Test
	void 注文は注文時刻の昇順に並べる() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		// ID の順と注文時刻の順を逆にする
		insertOrder(501, 30, "2026-11-28 11:50:00");
		insertOrder(502, 30, "2026-11-28 11:10:00");
		insertOrder(503, 30, "2026-11-28 11:30:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9002, 502, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9003, 503, 11, "三日月バーガー", 980, 1, 0);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains(502, 503, 501)));
	}

	@Test
	void 合計金額は取り消した数量を除き同じセッションの全注文を合計する() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertDish(12, "ポテト", 380);
		insertDish(13, "コーラ", 300);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrder(502, 30, "2026-11-28 11:30:00");
		// 980 × (3 - 1) = 1960
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 3, 1);
		// すべて取り消し：0
		insertOrderItem(9002, 501, 12, "ポテト", 380, 2, 2);
		// 300 × 1 = 300
		insertOrderItem(9003, 502, 13, "コーラ", 300, 1, 0);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9001)].effectiveQuantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9001)].amount").value(1960))
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9002)].effectiveQuantity").value(0))
				.andExpect(jsonPath("$.data.orders[0].items[?(@.orderItemId == 9002)].amount").value(0))
				.andExpect(jsonPath("$.data.totalAmount").value(2260))
				// floor(2260 × 10 ÷ 110) = floor(205.45…) = 205
				.andExpect(jsonPath("$.data.taxAmount").value(205));
	}

	@Test
	void 消費税額は税込合計から逆算し端数を切り捨てる() throws Exception {
		insertDish(11, "セット", 1000);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "セット", 1000, 1, 0);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalAmount").value(1000))
				// floor(1000 × 10 ÷ 110) = floor(90.90…) = 90（四捨五入なら 91）
				.andExpect(jsonPath("$.data.taxAmount").value(90));
	}

	@Test
	void 他のセッションの注文は含めない() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		// 同じテーブルの前のセッション
		insertClosedSession(29, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		insertOpenSession(30, 1, 2, false);
		// 別のテーブルのセッション
		insertOpenSession(31, 2, 2, false);
		insertOrder(500, 29, "2026-11-28 10:10:00");
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrder(502, 31, "2026-11-28 11:20:00");
		insertOrderItem(9000, 500, 11, "三日月バーガー", 980, 5, 0);
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(9002, 502, 11, "三日月バーガー", 980, 3, 0);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains(501)))
				.andExpect(jsonPath("$.data.totalAmount").value(980));
	}

	@Test
	void 明細の商品名と単価は注文時点の値を返す() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 1, 0);
		// 注文の後で商品マスタを変更する
		jdbcTemplate.update("UPDATE dishes SET name = '新・三日月バーガー', price = 1080 WHERE id = 11");

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.orders[0].items[0].unitPrice").value(980))
				.andExpect(jsonPath("$.data.totalAmount").value(980));
	}

	@Test
	void 会計済みのセッションも取得でき最後の終了済みなら再開できる() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 11:00:00", "2026-11-28 11:50:00");
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 2, 0);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID"))
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"))
				.andExpect(jsonPath("$.data.closedAt").value("2026-11-28T11:50:00+09:00"))
				.andExpect(jsonPath("$.data.orders", hasSize(1)))
				.andExpect(jsonPath("$.data.totalAmount").value(1960))
				.andExpect(jsonPath("$.data.taxAmount").value(178))
				.andExpect(jsonPath("$.data.canReopen").value(true));
	}

	@Test
	void 強制クローズしたセッションも最後の終了済みなら再開できる() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "FORCE_CLOSED", "2026-11-28 11:00:00", "2026-11-28 11:50:00");

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("FORCE_CLOSED"))
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"))
				.andExpect(jsonPath("$.data.closedAt").value("2026-11-28T11:50:00+09:00"))
				.andExpect(jsonPath("$.data.canReopen").value(true));
	}

	@Test
	void 最後に終了したセッションより前のセッションは再開できない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(29, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		insertClosedSession(30, 1, "PAID", "2026-11-28 11:00:00", "2026-11-28 11:50:00");

		getDetail(29)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.canReopen").value(false));
		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.canReopen").value(true));
	}

	@Test
	void 最後に終了したセッションはIDではなく終了日時で判定する() throws Exception {
		insertTable(1, "A-1");
		// ID が大きい方が先に終了している（例：再開したセッションを後から会計済みにした）
		insertClosedSession(30, 1, "PAID", "2026-11-28 09:00:00", "2026-11-28 11:50:00");
		insertClosedSession(31, 1, "FORCE_CLOSED", "2026-11-28 10:00:00", "2026-11-28 10:30:00");

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.canReopen").value(true));
		getDetail(31)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.canReopen").value(false));
	}

	@Test
	void 同じテーブルで新しい利用が始まっていれば再開できずテーブルの現在の状態を返す() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		insertOpenSession(31, 1, 4, true);

		getDetail(30)
				.andExpect(status().isOk())
				// このセッション自身の状態
				.andExpect(jsonPath("$.data.status").value("PAID"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.guestCount").value(2))
				// テーブルの現在の状態（セッション 31 が会計待ち）
				.andExpect(jsonPath("$.data.displayStatus").value("CHECKOUT_REQUESTED"))
				.andExpect(jsonPath("$.data.canReopen").value(false));
	}

	@Test
	void 他のテーブルの利用中セッションは再開の可否に影響しない() throws Exception {
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		insertOpenSession(31, 2, 2, false);

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"))
				.andExpect(jsonPath("$.data.canReopen").value(true));
	}

	@Test
	void 論理削除したテーブルのセッションも取得できるが再開できない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		jdbcTemplate.update("UPDATE dining_tables SET deleted = TRUE WHERE id = 1");

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.status").value("PAID"))
				.andExpect(jsonPath("$.data.canReopen").value(false));
	}

	// ---------------------------------------------------------------------
	// 会計済みにする（API 詳細仕様 5.9、US-16）
	// ---------------------------------------------------------------------

	@Test
	void 未ログインでは会計できない() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		mockMvc.perform(post("/api/admin/sessions/30/checkout")
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		assertThat(sessionStatus(30)).isEqualTo("OPEN");
		verifyNothingPublished();
	}

	@Test
	void CSRFトークンが無いと会計できない() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		mockMvc.perform(post("/api/admin/sessions/30/checkout").session(session))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(sessionStatus(30)).isEqualTo("OPEN");
		verifyNothingPublished();
	}

	@Test
	void 会計済みにするとセッションが終了する() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		checkout(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("会計済みにしました"))
				.andExpect(jsonPath("$.data.sessionId").value(30))
				.andExpect(jsonPath("$.data.status").value("PAID"))
				.andExpect(jsonPath("$.data.closedAt").value("2026-11-28T12:00:00+09:00"));

		assertThat(sessionStatus(30)).isEqualTo("PAID");
		assertThat(sessionClosedAt(30)).isEqualTo("2026-11-28 12:00:00");
	}

	@Test
	void 終了日時は秒までにそろえて返す() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		clock.setInstant(Instant.parse("2026-11-28T03:00:05.789Z"));

		checkout(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.closedAt").value("2026-11-28T12:00:05+09:00"));

		// 返した値と DB の値が一致する
		assertThat(sessionClosedAt(30)).isEqualTo("2026-11-28 12:00:05");
		getDetail(30).andExpect(jsonPath("$.data.closedAt").value("2026-11-28T12:00:05+09:00"));
	}

	@Test
	void 会計待ちのセッションも会計できる() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, true);

		checkout(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID"));

		assertThat(sessionStatus(30)).isEqualTo("PAID");
	}

	@Test
	void 会計後はテーブルが空席に戻り明細と合計は変わらない() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, true);
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 3, 1);

		checkout(30).andExpect(status().isOk());

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID"))
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"))
				.andExpect(jsonPath("$.data.guestCount").value(2))
				.andExpect(jsonPath("$.data.orders", hasSize(1)))
				.andExpect(jsonPath("$.data.orders[0].items[0].effectiveQuantity").value(2))
				.andExpect(jsonPath("$.data.totalAmount").value(1960))
				.andExpect(jsonPath("$.data.taxAmount").value(178))
				.andExpect(jsonPath("$.data.canReopen").value(true));
	}

	@Test
	void 会計してもカートは消さない() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		insertCartItem(30, 11, 2);

		checkout(30).andExpect(status().isOk());

		// 再開したときに元のカートに戻すため（US-09 受け入れ条件 3）
		assertThat(cartQuantity(30, 11)).isEqualTo(2);
	}

	@Test
	void 会計は他のテーブルのセッションに影響しない() throws Exception {
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		insertOpenSession(30, 1, 2, false);
		insertOpenSession(31, 2, 2, true);

		checkout(30).andExpect(status().isOk());

		assertThat(sessionStatus(31)).isEqualTo("OPEN");
		assertThat(jdbcTemplate.queryForObject("SELECT checkout_requested FROM table_sessions WHERE id = 31",
				Boolean.class)).isTrue();
	}

	@Test
	void 会計すると顧客端末に利用終了を通知する() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		checkout(30).andExpect(status().isOk());

		verify(realtimePublisher).sendToSession(sessionToken(30), RealtimeMessageType.SESSION_CLOSED, null);
	}

	@Test
	void 会計すると店舗側にテーブルが空席になったことを通知する() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 2, 0);

		checkout(30).andExpect(status().isOk());

		DashboardTableResponse table = capturePublishedTable();
		assertThat(table.tableId()).isEqualTo(1);
		assertThat(table.tableName()).isEqualTo("A-1");
		assertThat(table.displayStatus()).isEqualTo(TableDisplayStatus.VACANT);
		assertThat(table.sessionId()).isNull();
		assertThat(table.guestCount()).isNull();
		assertThat(table.startedAt()).isNull();
		assertThat(table.checkoutRequested()).isFalse();
		assertThat(table.totalAmount()).isZero();
		// 直前の利用を再開するときに使う
		assertThat(table.lastClosedSessionId()).isEqualTo(30);
	}

	@Test
	void 会計済みのセッションは再び会計できない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 11:00:00", "2026-11-28 11:50:00");

		checkout(30)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_CLOSED"))
				.andExpect(jsonPath("$.data").doesNotExist());

		// 終了日時を上書きしない
		assertThat(sessionStatus(30)).isEqualTo("PAID");
		assertThat(sessionClosedAt(30)).isEqualTo("2026-11-28 11:50:00");
		verifyNothingPublished();
	}

	@Test
	void 強制クローズしたセッションは会計できない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "FORCE_CLOSED", "2026-11-28 11:00:00", "2026-11-28 11:50:00");

		checkout(30)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_CLOSED"));

		assertThat(sessionStatus(30)).isEqualTo("FORCE_CLOSED");
		assertThat(sessionClosedAt(30)).isEqualTo("2026-11-28 11:50:00");
		verifyNothingPublished();
	}

	@Test
	void 存在しないセッションは会計できない() throws Exception {
		checkout(99999)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.data").doesNotExist());

		verifyNothingPublished();
	}

	@Test
	void 会計のセッションIDが数値でなければ入力エラー() throws Exception {
		postWithCsrf("/api/admin/sessions/abc/checkout")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	// ---------------------------------------------------------------------
	// 強制クローズする（API 詳細仕様 5.10、US-17）
	// ---------------------------------------------------------------------

	@Test
	void 未ログインでは強制クローズできない() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		mockMvc.perform(post("/api/admin/sessions/30/force-close")
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		assertThat(sessionStatus(30)).isEqualTo("OPEN");
		verifyNothingPublished();
	}

	@Test
	void CSRFトークンが無いと強制クローズできない() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		mockMvc.perform(post("/api/admin/sessions/30/force-close").session(session))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(sessionStatus(30)).isEqualTo("OPEN");
		verifyNothingPublished();
	}

	@Test
	void 強制クローズするとセッションが終了する() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		forceClose(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("利用を終了しました"))
				.andExpect(jsonPath("$.data.sessionId").value(30))
				.andExpect(jsonPath("$.data.status").value("FORCE_CLOSED"))
				.andExpect(jsonPath("$.data.closedAt").value("2026-11-28T12:00:00+09:00"));

		assertThat(sessionStatus(30)).isEqualTo("FORCE_CLOSED");
		assertThat(sessionClosedAt(30)).isEqualTo("2026-11-28 12:00:00");
		getDetail(30)
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"))
				.andExpect(jsonPath("$.data.canReopen").value(true));
	}

	@Test
	void 会計待ちのセッションも強制クローズできる() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, true);

		forceClose(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("FORCE_CLOSED"));
	}

	@Test
	void 強制クローズしてもカートと注文は消さない() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		insertCartItem(30, 11, 1);
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 2, 0);

		forceClose(30).andExpect(status().isOk());

		assertThat(cartQuantity(30, 11)).isEqualTo(1);
		getDetail(30)
				.andExpect(jsonPath("$.data.orders", hasSize(1)))
				.andExpect(jsonPath("$.data.totalAmount").value(1960));
	}

	@Test
	void 強制クローズすると顧客端末と店舗側に通知する() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		forceClose(30).andExpect(status().isOk());

		verify(realtimePublisher).sendToSession(sessionToken(30), RealtimeMessageType.SESSION_CLOSED, null);
		DashboardTableResponse table = capturePublishedTable();
		assertThat(table.tableId()).isEqualTo(1);
		assertThat(table.displayStatus()).isEqualTo(TableDisplayStatus.VACANT);
		assertThat(table.sessionId()).isNull();
		assertThat(table.totalAmount()).isZero();
		assertThat(table.lastClosedSessionId()).isEqualTo(30);
	}

	@Test
	void 強制クローズしたセッションは再び強制クローズできない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "FORCE_CLOSED", "2026-11-28 11:00:00", "2026-11-28 11:50:00");

		forceClose(30)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_CLOSED"));

		assertThat(sessionClosedAt(30)).isEqualTo("2026-11-28 11:50:00");
		verifyNothingPublished();
	}

	@Test
	void 会計済みのセッションは強制クローズできない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 11:00:00", "2026-11-28 11:50:00");

		forceClose(30)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_CLOSED"));

		// 会計済みのまま（売上統計の対象から外れない）
		assertThat(sessionStatus(30)).isEqualTo("PAID");
		assertThat(sessionClosedAt(30)).isEqualTo("2026-11-28 11:50:00");
		verifyNothingPublished();
	}

	@Test
	void 存在しないセッションは強制クローズできない() throws Exception {
		forceClose(99999)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));

		verifyNothingPublished();
	}

	@Test
	void 強制クローズのセッションIDが数値でなければ入力エラー() throws Exception {
		postWithCsrf("/api/admin/sessions/abc/force-close")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	// ---------------------------------------------------------------------
	// 会計・強制クローズの同時実行（技術設計書 5.5）
	// ---------------------------------------------------------------------

	@Test
	void 会計と強制クローズを同時に行っても終了するのは1回だけ() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		List<Callable<TableSessionStatus>> tasks = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			tasks.add(() -> adminSessionService.checkout(30).status());
			tasks.add(() -> adminSessionService.forceClose(30).status());
		}
		List<Object> results = runConcurrently(tasks);

		List<Object> succeeded = results.stream().filter(r -> r instanceof TableSessionStatus).toList();
		assertThat(succeeded).hasSize(1);
		assertThat(results).filteredOn(r -> r instanceof ErrorCode)
				.hasSize(tasks.size() - 1)
				.containsOnly(ErrorCode.ALREADY_CLOSED);
		// DB の状態は成功した操作の結果と一致する
		assertThat(sessionStatus(30)).isEqualTo(((TableSessionStatus) succeeded.get(0)).name());
		verify(realtimePublisher, times(1)).sendToSession(sessionToken(30), RealtimeMessageType.SESSION_CLOSED,
				null);
	}

	@Test
	void 会計と取消を同時に行っても会計後に取り消されない() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 2, 0);

		for (int round = 0; round < 5; round++) {
			jdbcTemplate.update("UPDATE table_sessions SET status = 'OPEN', closed_at = NULL WHERE id = 30");
			jdbcTemplate.update("UPDATE order_items SET cancelled_quantity = 0 WHERE id = 9001");

			List<Callable<Object>> tasks = List.of(
					() -> adminSessionService.checkout(30).status(),
					() -> orderService.cancelOrderItem(9001, 1).cancelledQuantity());
			List<Object> results = runConcurrently(tasks);

			// 会計は必ず成功する（取消はセッションを終了しない）
			assertThat(results.get(0)).isEqualTo(TableSessionStatus.PAID);
			assertThat(sessionStatus(30)).isEqualTo("PAID");
			if (results.get(1) instanceof ErrorCode code) {
				// 会計の後に取消が来た：取消は失敗し、数量は変わらない
				assertThat(code).isEqualTo(ErrorCode.ALREADY_CLOSED);
				assertThat(cancelledQuantity(9001)).isZero();
			} else {
				// 取消の後に会計が来た：取消は反映されている
				assertThat(results.get(1)).isEqualTo(1);
				assertThat(cancelledQuantity(9001)).isEqualTo(1);
			}
		}
	}

	// ---------------------------------------------------------------------
	// 直前の利用を再開する（API 詳細仕様 5.11、US-18）
	// ---------------------------------------------------------------------

	@Test
	void 未ログインでは再開できない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");

		mockMvc.perform(post("/api/admin/tables/1/reopen-last-session")
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		assertThat(sessionStatus(30)).isEqualTo("PAID");
		verifyNothingPublished();
	}

	@Test
	void CSRFトークンが無いと再開できない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");

		mockMvc.perform(post("/api/admin/tables/1/reopen-last-session").session(session))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(sessionStatus(30)).isEqualTo("PAID");
		verifyNothingPublished();
	}

	@Test
	void 会計済みのセッションを元の人数と開始日時のまま利用中に戻す() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		jdbcTemplate.update("UPDATE table_sessions SET guest_count = 4 WHERE id = 30");

		reopen(1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("利用を再開しました"))
				.andExpect(jsonPath("$.data.sessionId").value(30))
				.andExpect(jsonPath("$.data.tableId").value(1))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.guestCount").value(4))
				.andExpect(jsonPath("$.data.status").value("OPEN"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.startedAt").value("2026-11-28T10:00:00+09:00"))
				.andExpect(jsonPath("$.data.closedAt").isEmpty());

		assertThat(sessionStatus(30)).isEqualTo("OPEN");
		assertThat(sessionClosedAt(30)).isNull();
		// セッショントークンは変えない（顧客端末は再読み込みで元の画面に戻る。US-09 受け入れ条件 3）
		assertThat(jdbcTemplate.queryForObject("SELECT session_token FROM table_sessions WHERE id = 30",
				String.class)).isEqualTo(sessionToken(30));
	}

	@Test
	void 強制クローズしたセッションも再開できる() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "FORCE_CLOSED", "2026-11-28 10:00:00", "2026-11-28 10:50:00");

		reopen(1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.sessionId").value(30))
				.andExpect(jsonPath("$.data.status").value("OPEN"));

		assertThat(sessionStatus(30)).isEqualTo("OPEN");
	}

	@Test
	void 再開すると会計待ちは解除される() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		jdbcTemplate.update("UPDATE table_sessions SET checkout_requested = TRUE WHERE id = 30");

		reopen(1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.checkoutRequested").value(false));

		getDetail(30)
				.andExpect(jsonPath("$.data.checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.displayStatus").value("IN_USE"));
	}

	@Test
	void 再開しても注文履歴とカートは元のまま() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertDish(12, "ポテト", 380);
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		insertOrder(501, 30, "2026-11-28 10:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 3, 1);
		insertCartItem(30, 12, 2);

		reopen(1).andExpect(status().isOk());

		getDetail(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("OPEN"))
				.andExpect(jsonPath("$.data.displayStatus").value("IN_USE"))
				.andExpect(jsonPath("$.data.closedAt").isEmpty())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains(501)))
				.andExpect(jsonPath("$.data.orders[0].items[0].cancelledQuantity").value(1))
				.andExpect(jsonPath("$.data.totalAmount").value(1960))
				.andExpect(jsonPath("$.data.canReopen").value(false));
		assertThat(cartQuantity(30, 12)).isEqualTo(2);
	}

	@Test
	void 再開するのは終了日時が最も新しいセッションでそれより前は終了のまま() throws Exception {
		insertTable(1, "A-1");
		// ID の順と終了日時の順を逆にする
		insertClosedSession(30, 1, "PAID", "2026-11-28 09:00:00", "2026-11-28 11:50:00");
		insertClosedSession(31, 1, "FORCE_CLOSED", "2026-11-28 10:00:00", "2026-11-28 10:30:00");
		insertClosedSession(29, 1, "PAID", "2026-11-28 08:00:00", "2026-11-28 08:50:00");

		reopen(1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.sessionId").value(30));

		assertThat(sessionStatus(30)).isEqualTo("OPEN");
		assertThat(sessionStatus(31)).isEqualTo("FORCE_CLOSED");
		assertThat(sessionClosedAt(31)).isEqualTo("2026-11-28 10:30:00");
		assertThat(sessionStatus(29)).isEqualTo("PAID");
		assertThat(sessionClosedAt(29)).isEqualTo("2026-11-28 08:50:00");
	}

	@Test
	void 他のテーブルのセッションは再開しない() throws Exception {
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		// テーブル 2 の方が後に終了している
		insertClosedSession(31, 2, "PAID", "2026-11-28 10:00:00", "2026-11-28 11:50:00");

		reopen(1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.sessionId").value(30))
				.andExpect(jsonPath("$.data.tableId").value(1));

		assertThat(sessionStatus(31)).isEqualTo("PAID");
	}

	@Test
	void 他のテーブルが利用中でも再開できる() throws Exception {
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		insertOpenSession(31, 2, 2, false);

		reopen(1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.sessionId").value(30));
	}

	@Test
	void 再開すると店舗側にテーブルが利用中になったことを通知する() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		insertOrder(501, 30, "2026-11-28 10:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 2, 0);

		reopen(1).andExpect(status().isOk());

		DashboardTableResponse table = capturePublishedTable();
		assertThat(table.tableId()).isEqualTo(1);
		assertThat(table.tableName()).isEqualTo("A-1");
		assertThat(table.displayStatus()).isEqualTo(TableDisplayStatus.IN_USE);
		assertThat(table.sessionId()).isEqualTo(30);
		assertThat(table.guestCount()).isEqualTo(2);
		assertThat(table.startedAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T10:00:00+09:00"));
		assertThat(table.checkoutRequested()).isFalse();
		assertThat(table.totalAmount()).isEqualTo(1960);
	}

	@Test
	void 新しい利用が始まっているテーブルでは再開できない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		insertOpenSession(31, 1, 3, false);

		reopen(1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("REOPEN_NOT_ALLOWED"))
				// 押せない理由を画面に表示する（US-18 受け入れ条件 3）
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.data").doesNotExist());

		assertThat(sessionStatus(30)).isEqualTo("PAID");
		assertThat(sessionClosedAt(30)).isEqualTo("2026-11-28 10:50:00");
		assertThat(sessionStatus(31)).isEqualTo("OPEN");
		verifyNothingPublished();
	}

	@Test
	void 終了した利用が無いテーブルでは再開できない() throws Exception {
		insertTable(1, "A-1");

		reopen(1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("REOPEN_NOT_ALLOWED"))
				.andExpect(jsonPath("$.message").isNotEmpty());

		verifyNothingPublished();
	}

	@Test
	void 論理削除したテーブルでは再開できない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		jdbcTemplate.update("UPDATE dining_tables SET deleted = TRUE WHERE id = 1");

		reopen(1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("REOPEN_NOT_ALLOWED"))
				.andExpect(jsonPath("$.message").isNotEmpty());

		assertThat(sessionStatus(30)).isEqualTo("PAID");
		verifyNothingPublished();
	}

	@Test
	void 存在しないテーブルでは再開できない() throws Exception {
		reopen(99999)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.data").doesNotExist());

		verifyNothingPublished();
	}

	@Test
	void テーブルIDが数値でなければ入力エラー() throws Exception {
		postWithCsrf("/api/admin/tables/abc/reopen-last-session")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void 再開した直後にもう一度再開はできない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(29, 1, "PAID", "2026-11-28 09:00:00", "2026-11-28 09:50:00");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");

		reopen(1).andExpect(status().isOk());
		// セッション 30 が利用中のため、29 を続けて再開することはできない
		reopen(1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("REOPEN_NOT_ALLOWED"));

		assertThat(sessionStatus(29)).isEqualTo("PAID");
		assertThat(sessionStatus(30)).isEqualTo("OPEN");
	}

	@Test
	void 会計済みから再開したセッションは再び会計済みにできる() throws Exception {
		insertDish(11, "三日月バーガー", 980);
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);
		insertOrder(501, 30, "2026-11-28 11:10:00");
		insertOrderItem(9001, 501, 11, "三日月バーガー", 980, 2, 0);

		checkout(30).andExpect(status().isOk());
		reopen(1).andExpect(status().isOk());
		// 再開している間は会計済みではない（売上統計から除外される。US-18 受け入れ条件 2）
		assertThat(sessionStatus(30)).isEqualTo("OPEN");
		assertThat(sessionClosedAt(30)).isNull();

		clock.setInstant(Instant.parse("2026-11-28T03:30:00Z"));
		checkout(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID"))
				.andExpect(jsonPath("$.data.closedAt").value("2026-11-28T12:30:00+09:00"));

		assertThat(sessionStatus(30)).isEqualTo("PAID");
		assertThat(sessionClosedAt(30)).isEqualTo("2026-11-28 12:30:00");
		getDetail(30)
				.andExpect(jsonPath("$.data.totalAmount").value(1960))
				.andExpect(jsonPath("$.data.canReopen").value(true));
	}

	@Test
	void 再開したセッションを強制クローズすると会計済みではなくなる() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		checkout(30).andExpect(status().isOk());
		reopen(1).andExpect(status().isOk());
		forceClose(30)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("FORCE_CLOSED"));

		assertThat(sessionStatus(30)).isEqualTo("FORCE_CLOSED");
	}

	@Test
	void 同じテーブルで同時に再開しても利用中になるのは1つだけ() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(29, 1, "PAID", "2026-11-28 09:00:00", "2026-11-28 09:50:00");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");

		List<Callable<Long>> tasks = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			tasks.add(() -> adminSessionService.reopenLastSession(1).sessionId());
		}
		List<Object> results = runConcurrently(tasks);

		assertThat(results).filteredOn(r -> r instanceof Long).containsExactly(30L);
		assertThat(results).filteredOn(r -> r instanceof ErrorCode)
				.hasSize(tasks.size() - 1)
				.containsOnly(ErrorCode.REOPEN_NOT_ALLOWED);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM table_sessions WHERE table_id = 1 AND status = 'OPEN'", Integer.class))
				.isEqualTo(1);
		assertThat(sessionStatus(29)).isEqualTo("PAID");
	}

	@Test
	void 再開と強制クローズを同時に行っても状態が矛盾しない() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID", "2026-11-28 10:00:00", "2026-11-28 10:50:00");
		insertOpenSession(31, 1, 2, false);

		for (int round = 0; round < 5; round++) {
			jdbcTemplate.update("UPDATE table_sessions SET status = 'OPEN', closed_at = NULL WHERE id = 31");

			// テーブル 1 の利用中セッション 31 を強制クローズしながら、テーブル 1 の再開を試みる
			List<Callable<Object>> tasks = List.of(
					() -> adminSessionService.forceClose(31).status(),
					() -> adminSessionService.reopenLastSession(1).sessionId());
			List<Object> results = runConcurrently(tasks);

			// 強制クローズは必ず成功する
			assertThat(results.get(0)).isEqualTo(TableSessionStatus.FORCE_CLOSED);
			if (results.get(1) instanceof ErrorCode code) {
				// 強制クローズの前に再開を判定した：31 が利用中のため再開できない
				assertThat(code).isEqualTo(ErrorCode.REOPEN_NOT_ALLOWED);
				assertThat(sessionStatus(31)).isEqualTo("FORCE_CLOSED");
			} else {
				// 強制クローズの後に再開した：最後に終了した 31 が再開される
				assertThat(results.get(1)).isEqualTo(31L);
				assertThat(sessionStatus(31)).isEqualTo("OPEN");
			}
			// どちらの場合も 30 は再開されず、テーブルの OPEN は 1 つまで
			assertThat(sessionStatus(30)).isEqualTo("PAID");
			assertThat(jdbcTemplate.queryForObject(
					"SELECT COUNT(*) FROM table_sessions WHERE table_id = 1 AND status = 'OPEN'", Integer.class))
					.isLessThanOrEqualTo(1);
		}
	}

	// ---------------------------------------------------------------------
	// テストデータ
	// ---------------------------------------------------------------------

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

	/** 2026-11-28 11:00 に始まった利用中のセッション */
	private void insertOpenSession(long id, long tableId, int guestCount, boolean checkoutRequested) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, ?, 'OPEN', ?, '2026-11-28 11:00:00', NULL)
				""", id, sessionToken(id), tableId, guestCount, checkoutRequested);
	}

	/** 人数 2 の終了済みのセッション */
	private void insertClosedSession(long id, long tableId, String status, String startedAt, String closedAt) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, 2, ?, FALSE, ?, ?)
				""", id, sessionToken(id), tableId, status, startedAt, closedAt);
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

	private void insertCartItem(long sessionId, long dishId, int quantity) {
		jdbcTemplate.update("INSERT INTO cart_items (session_id, dish_id, quantity) VALUES (?, ?, ?)",
				sessionId, dishId, quantity);
	}

	private String sessionStatus(long sessionId) {
		return jdbcTemplate.queryForObject("SELECT status FROM table_sessions WHERE id = ?", String.class,
				sessionId);
	}

	private String sessionClosedAt(long sessionId) {
		return jdbcTemplate.queryForObject(
				"SELECT DATE_FORMAT(closed_at, '%Y-%m-%d %H:%i:%s') FROM table_sessions WHERE id = ?", String.class,
				sessionId);
	}

	private Integer cartQuantity(long sessionId, long dishId) {
		List<Integer> quantities = jdbcTemplate.queryForList(
				"SELECT quantity FROM cart_items WHERE session_id = ? AND dish_id = ?", Integer.class, sessionId,
				dishId);
		return quantities.isEmpty() ? null : quantities.get(0);
	}

	private int cancelledQuantity(long orderItemId) {
		return jdbcTemplate.queryForObject("SELECT cancelled_quantity FROM order_items WHERE id = ?", Integer.class,
				orderItemId);
	}

	private void verifyNothingPublished() {
		verify(realtimePublisher, never()).sendToSession(anyString(), any(), any());
		verify(realtimePublisher, never()).sendToAdmin(any(), any());
	}

	/** 店舗側に送った TABLE_STATUS_CHANGED のテーブル（1 回だけ送ること） */
	private DashboardTableResponse capturePublishedTable() {
		ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
		verify(realtimePublisher).sendToAdmin(eq(RealtimeMessageType.TABLE_STATUS_CHANGED), data.capture());
		assertThat(data.getValue()).isInstanceOf(DashboardTableResponse.class);
		return (DashboardTableResponse) data.getValue();
	}

	/**
	 * タスクを同時に開始し、結果を順に返す。成功は戻り値、業務エラーは ErrorCode。
	 */
	private <T> List<Object> runConcurrently(List<? extends Callable<? extends T>> tasks) throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Object>> futures = new ArrayList<>();
		try {
			for (Callable<? extends T> task : tasks) {
				futures.add(executor.submit(() -> {
					start.await();
					try {
						return (Object) task.call();
					} catch (BusinessException e) {
						return e.getErrorCode();
					}
				}));
			}
			start.countDown();
			List<Object> results = new ArrayList<>();
			for (Future<Object> future : futures) {
				results.add(future.get(30, TimeUnit.SECONDS));
			}
			return results;
		} finally {
			executor.shutdownNow();
		}
	}

	private ResultActions getDetail(long sessionId) throws Exception {
		return mockMvc.perform(get("/api/admin/sessions/" + sessionId).session(session));
	}

	private ResultActions checkout(long sessionId) throws Exception {
		return postWithCsrf("/api/admin/sessions/" + sessionId + "/checkout");
	}

	private ResultActions forceClose(long sessionId) throws Exception {
		return postWithCsrf("/api/admin/sessions/" + sessionId + "/force-close");
	}

	private ResultActions reopen(long tableId) throws Exception {
		return postWithCsrf("/api/admin/tables/" + tableId + "/reopen-last-session");
	}

	private ResultActions postWithCsrf(String path) throws Exception {
		return mockMvc.perform(post(path)
				.session(session)
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue()));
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
