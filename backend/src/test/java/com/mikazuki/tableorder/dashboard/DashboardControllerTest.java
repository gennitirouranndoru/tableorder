package com.mikazuki.tableorder.dashboard;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import com.mikazuki.tableorder.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

/**
 * ダッシュボード取得（US-12、US-15、API 詳細仕様 5.5、2.6、2.7）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DashboardControllerTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private MockHttpSession session;

	@BeforeEach
	void setUp() throws Exception {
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
		session = login();
	}

	@Test
	void 未ログインでは取得できない() throws Exception {
		mockMvc.perform(get("/api/admin/dashboard"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void テーブルも呼び出しも無いときは空の配列を返す() throws Exception {
		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("OK"))
				.andExpect(jsonPath("$.data.tables", hasSize(0)))
				.andExpect(jsonPath("$.data.recentCalls", hasSize(0)));
	}

	@Test
	void 空席のテーブルは利用セッションの項目が空になる() throws Exception {
		insertTable(1, "A-1", false);

		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables", hasSize(1)))
				.andExpect(jsonPath("$.data.tables[0].tableId").value(1))
				.andExpect(jsonPath("$.data.tables[0].tableName").value("A-1"))
				.andExpect(jsonPath("$.data.tables[0].displayStatus").value("VACANT"))
				.andExpect(jsonPath("$.data.tables[0].sessionId").value(nullValue()))
				.andExpect(jsonPath("$.data.tables[0].guestCount").value(nullValue()))
				.andExpect(jsonPath("$.data.tables[0].startedAt").value(nullValue()))
				.andExpect(jsonPath("$.data.tables[0].checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.tables[0].totalAmount").value(0))
				.andExpect(jsonPath("$.data.tables[0].lastClosedSessionId").value(nullValue()));
	}

	@Test
	void 利用中のテーブルは人数と開始日時と確定済みの合計金額を返す() throws Exception {
		insertDish(1, 980);
		insertDish(2, 380);
		insertTable(1, "A-1", false);
		insertOpenSession(10, 1, 3, false, "2026-11-28 19:30:00");
		// 980 × 2 + 380 × (3 − 1) = 2720。取り消した数量は含めない
		insertOrder(100, 10, "2026-11-28 19:35:00");
		insertOrderItem(100, 1, 980, 2, 0);
		insertOrderItem(100, 2, 380, 3, 1);
		// カートは合計に含めない
		jdbcTemplate.update("INSERT INTO cart_items (session_id, dish_id, quantity) VALUES (10, 1, 5)");

		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables[0].displayStatus").value("IN_USE"))
				.andExpect(jsonPath("$.data.tables[0].sessionId").value(10))
				.andExpect(jsonPath("$.data.tables[0].guestCount").value(3))
				.andExpect(jsonPath("$.data.tables[0].startedAt").value("2026-11-28T19:30:00+09:00"))
				.andExpect(jsonPath("$.data.tables[0].checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.tables[0].totalAmount").value(2720));
	}

	@Test
	void 会計待ちのテーブルは会計待ちとして返す() throws Exception {
		insertTable(1, "A-1", false);
		insertOpenSession(10, 1, 2, true, "2026-11-28 19:30:00");

		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables[0].displayStatus").value("CHECKOUT_REQUESTED"))
				.andExpect(jsonPath("$.data.tables[0].checkoutRequested").value(true))
				.andExpect(jsonPath("$.data.tables[0].guestCount").value(2));
	}

	@Test
	void 終了済みのセッションは状態と合計金額に含めず最後に終了したものを返す() throws Exception {
		insertDish(1, 980);
		insertTable(1, "A-1", false);
		insertClosedSession(10, 1, "PAID", "2026-11-28 18:00:00", "2026-11-28 18:50:00");
		insertClosedSession(11, 1, "FORCE_CLOSED", "2026-11-28 19:00:00", "2026-11-28 19:10:00");
		insertOrder(100, 10, "2026-11-28 18:10:00");
		insertOrderItem(100, 1, 980, 1, 0);

		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables[0].displayStatus").value("VACANT"))
				.andExpect(jsonPath("$.data.tables[0].sessionId").value(nullValue()))
				.andExpect(jsonPath("$.data.tables[0].totalAmount").value(0))
				.andExpect(jsonPath("$.data.tables[0].lastClosedSessionId").value(11));
	}

	@Test
	void 論理削除したテーブルは返さずテーブル名の昇順に並べる() throws Exception {
		insertTable(1, "B-1", false);
		insertTable(2, "A-2", false);
		insertTable(3, "A-1", false);
		insertTable(4, "A-0", true);

		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables", hasSize(3)))
				.andExpect(jsonPath("$.data.tables[0].tableName").value("A-1"))
				.andExpect(jsonPath("$.data.tables[1].tableName").value("A-2"))
				.andExpect(jsonPath("$.data.tables[2].tableName").value("B-1"));
	}

	@Test
	void 呼び出し履歴をテーブル名と種別付きで新しい順に返す() throws Exception {
		insertTable(1, "A-1", false);
		insertTable(2, "A-2", false);
		insertOpenSession(10, 1, 2, false, "2026-11-28 19:00:00");
		insertOpenSession(20, 2, 2, false, "2026-11-28 19:00:00");
		insertCall(1, 10, "WATER", "2026-11-28 19:10:00");
		insertCall(2, 20, "CHECKOUT", "2026-11-28 19:30:00");
		insertCall(3, 10, "STAFF", "2026-11-28 19:20:00");

		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.recentCalls", hasSize(3)))
				.andExpect(jsonPath("$.data.recentCalls[0].callId").value(2))
				.andExpect(jsonPath("$.data.recentCalls[0].tableId").value(2))
				.andExpect(jsonPath("$.data.recentCalls[0].tableName").value("A-2"))
				.andExpect(jsonPath("$.data.recentCalls[0].sessionId").value(20))
				.andExpect(jsonPath("$.data.recentCalls[0].callType").value("CHECKOUT"))
				.andExpect(jsonPath("$.data.recentCalls[0].calledAt").value("2026-11-28T19:30:00+09:00"))
				.andExpect(jsonPath("$.data.recentCalls[1].callId").value(3))
				.andExpect(jsonPath("$.data.recentCalls[1].callType").value("STAFF"))
				.andExpect(jsonPath("$.data.recentCalls[2].callId").value(1))
				.andExpect(jsonPath("$.data.recentCalls[2].callType").value("WATER"));
	}

	@Test
	void 呼び出し履歴は最大二十件() throws Exception {
		insertTable(1, "A-1", false);
		insertOpenSession(10, 1, 2, false, "2026-11-28 18:00:00");
		// 1 分ずつ新しくなる 21 件。最も古い callId = 1 は返さない
		for (int i = 1; i <= 21; i++) {
			insertCall(i, 10, "WATER", String.format("2026-11-28 19:%02d:00", i));
		}

		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.recentCalls", hasSize(20)))
				.andExpect(jsonPath("$.data.recentCalls[0].callId").value(21))
				.andExpect(jsonPath("$.data.recentCalls[19].callId").value(2));
	}

	private void insertTable(long id, String name, boolean deleted) {
		// テーブルトークンは 22 文字
		String token = String.format("token%017d", id);
		jdbcTemplate.update("INSERT INTO dining_tables (id, name, table_token, deleted) VALUES (?, ?, ?, ?)",
				id, name, token, deleted);
	}

	private void insertDish(long id, int price) {
		jdbcTemplate.update("INSERT IGNORE INTO categories (id, name, sort_order) VALUES (1, 'バーガー', 1)");
		jdbcTemplate.update(
				"INSERT INTO dishes (id, category_id, name, price, sort_order) VALUES (?, 1, ?, ?, ?)",
				id, "商品" + id, price, id);
	}

	private void insertOpenSession(long id, long tableId, int guestCount, boolean checkoutRequested,
			String startedAt) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, ?, 'OPEN', ?, ?, NULL)
				""", id, sessionToken(id), tableId, guestCount, checkoutRequested, startedAt);
	}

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

	private void insertOrderItem(long orderId, long dishId, int unitPrice, int quantity, int cancelledQuantity) {
		jdbcTemplate.update("""
				INSERT INTO order_items (order_id, dish_id, dish_name, unit_price, quantity, cancelled_quantity)
				VALUES (?, ?, ?, ?, ?, ?)
				""", orderId, dishId, "商品" + dishId, unitPrice, quantity, cancelledQuantity);
	}

	private void insertCall(long id, long sessionId, String callType, String calledAt) {
		jdbcTemplate.update("INSERT INTO staff_calls (id, session_id, call_type, called_at) VALUES (?, ?, ?, ?)",
				id, sessionId, callType, calledAt);
	}

	// 画面と同じ手順でログインする（CSRF の Cookie を受け取り、ヘッダーに付けて送る）
	private MockHttpSession login() throws Exception {
		Cookie csrfCookie = mockMvc.perform(get("/api/admin/auth/me")).andReturn().getResponse()
				.getCookie("XSRF-TOKEN");
		return (MockHttpSession) mockMvc.perform(post("/api/admin/auth/login")
				.cookie(csrfCookie)
				.header("X-XSRF-TOKEN", csrfCookie.getValue())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + INITIAL_PASSWORD + "\"}"))
				.andExpect(status().isOk())
				.andReturn().getRequest().getSession(false);
	}
}
