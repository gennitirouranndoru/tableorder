package com.mikazuki.tableorder.order;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.mikazuki.tableorder.MutableClock;
import com.mikazuki.tableorder.TestcontainersConfiguration;
import com.mikazuki.tableorder.config.ClockConfig;

/**
 * 注文履歴画面（SC-C-05）から呼ぶ注文履歴 API（F-C-07、US-07、API 詳細仕様 4.10）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, CustomerOrderHistoryControllerTest.ClockTestConfig.class })
class CustomerOrderHistoryControllerTest {

	private static final String ORDERS = "/api/customer/orders";
	private static final String SESSION_TOKEN_HEADER = "X-Session-Token";
	/** テーブル 1 の利用中のセッション */
	private static final long SESSION_ID = 1;
	/** 2026-11-28 12:00:00（Asia/Tokyo） */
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
	// 一覧と合計（US-07 受け入れ条件 1）
	// ---------------------------------------------------------------------

	@Test
	void 注文が無ければ空の一覧と合計0円を返す() throws Exception {
		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("OK"))
				.andExpect(jsonPath("$.data.orders", empty()))
				.andExpect(jsonPath("$.data.totalAmount").value(0))
				.andExpect(jsonPath("$.data.taxAmount").value(0));
	}

	@Test
	void 注文した商品_数量_金額と税込合計_内消費税額を返す() throws Exception {
		long orderId = insertOrder(SESSION_ID, "2026-11-28 11:42:00");
		long burgerItemId = insertOrderItem(orderId, 11, "三日月バーガー", 980, 2, 0);
		insertOrderItem(orderId, 21, "ポテト", 350, 1, 0);

		// 合計 980×2 + 350 = 2310、税 floor(2310×10÷110) = 210
		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].orderId").value(orderId))
				.andExpect(jsonPath("$.data.orders[0].orderedAt").value("2026-11-28T11:42:00+09:00"))
				.andExpect(jsonPath("$.data.orders[0].items[*].dishId", contains(11, 21)))
				.andExpect(jsonPath("$.data.orders[0].items[0].orderItemId").value(burgerItemId))
				.andExpect(jsonPath("$.data.orders[0].items[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.orders[0].items[0].unitPrice").value(980))
				.andExpect(jsonPath("$.data.orders[0].items[0].quantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[0].cancelledQuantity").value(0))
				.andExpect(jsonPath("$.data.orders[0].items[0].effectiveQuantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[0].amount").value(1960))
				.andExpect(jsonPath("$.data.orders[0].items[1].amount").value(350))
				.andExpect(jsonPath("$.data.totalAmount").value(2310))
				.andExpect(jsonPath("$.data.taxAmount").value(210));
	}

	@Test
	void 複数の注文を注文時刻の昇順で返し_合計はすべての注文の合計() throws Exception {
		// 登録順（ID 順）と注文時刻の順をわざと逆にする
		long later = insertOrder(SESSION_ID, "2026-11-28 12:30:00");
		insertOrderItem(later, 31, "コーラ", 300, 2, 0);
		long earlier = insertOrder(SESSION_ID, "2026-11-28 11:15:00");
		insertOrderItem(earlier, 11, "三日月バーガー", 980, 1, 0);
		long middle = insertOrder(SESSION_ID, "2026-11-28 12:00:00");
		insertOrderItem(middle, 21, "ポテト", 350, 1, 0);

		// 980 + 350 + 300×2 = 1930、税 floor(1930×10÷110) = 175
		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains((int) earlier, (int) middle, (int) later)))
				.andExpect(jsonPath("$.data.orders[*].orderedAt", contains("2026-11-28T11:15:00+09:00",
						"2026-11-28T12:00:00+09:00", "2026-11-28T12:30:00+09:00")))
				.andExpect(jsonPath("$.data.totalAmount").value(1930))
				.andExpect(jsonPath("$.data.taxAmount").value(175));
	}

	@Test
	void 注文時刻が同じ注文は登録順に並べる() throws Exception {
		long first = insertOrder(SESSION_ID, "2026-11-28 12:00:00");
		insertOrderItem(first, 11, "三日月バーガー", 980, 1, 0);
		long second = insertOrder(SESSION_ID, "2026-11-28 12:00:00");
		insertOrderItem(second, 21, "ポテト", 350, 1, 0);

		getHistory(SESSION_ID)
				.andExpect(jsonPath("$.data.orders[*].orderId", contains((int) first, (int) second)));
	}

	@Test
	void 注文確定APIで作った注文が履歴に追加され_合計が注文確定の応答と一致する() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		mockMvc.perform(post(ORDERS).header(SESSION_TOKEN_HEADER, sessionToken(SESSION_ID)))
				.andExpect(status().isCreated());
		clock.setInstant(NOON.plusSeconds(600));
		insertCartItem(SESSION_ID, 21, 1);
		mockMvc.perform(post(ORDERS).header(SESSION_TOKEN_HEADER, sessionToken(SESSION_ID)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.totalAmount").value(2310))
				.andExpect(jsonPath("$.data.taxAmount").value(210));

		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderedAt",
						contains("2026-11-28T12:00:00+09:00", "2026-11-28T12:10:00+09:00")))
				.andExpect(jsonPath("$.data.orders[0].items[*].dishId", contains(11)))
				.andExpect(jsonPath("$.data.orders[1].items[*].dishId", contains(21)))
				.andExpect(jsonPath("$.data.totalAmount").value(2310))
				.andExpect(jsonPath("$.data.taxAmount").value(210));
	}

	@Test
	void 商品名と単価は注文時点の値で_後で商品を変更_削除しても変わらない() throws Exception {
		long orderId = insertOrder(SESSION_ID, "2026-11-28 11:42:00");
		insertOrderItem(orderId, 11, "三日月バーガー", 980, 1, 0);
		insertOrderItem(orderId, 21, "ポテト", 350, 1, 0);
		jdbcTemplate.update("UPDATE dishes SET name = '三日月バーガーDX', price = 1500 WHERE id = 11");
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 21");

		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items[*].dishName", contains("三日月バーガー", "ポテト")))
				.andExpect(jsonPath("$.data.orders[0].items[*].unitPrice", contains(980, 350)))
				.andExpect(jsonPath("$.data.totalAmount").value(1330));
	}

	@Test
	void 顧客向けの注文には店舗向けの項目とセッショントークンを含めない() throws Exception {
		long orderId = insertOrder(SESSION_ID, "2026-11-28 11:42:00");
		insertOrderItem(orderId, 11, "三日月バーガー", 980, 1, 0);

		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].sessionId").doesNotExist())
				.andExpect(jsonPath("$.data.orders[0].sessionStatus").doesNotExist())
				.andExpect(jsonPath("$.data.orders[0].tableId").doesNotExist())
				.andExpect(jsonPath("$.data.orders[0].tableName").doesNotExist())
				.andExpect(jsonPath("$.data.sessionToken").doesNotExist());
	}

	// ---------------------------------------------------------------------
	// 取消（US-07 受け入れ条件 2）
	// ---------------------------------------------------------------------

	@Test
	void 一部取消の明細は取消数量を返し_金額と合計から取消分を除く() throws Exception {
		long orderId = insertOrder(SESSION_ID, "2026-11-28 11:42:00");
		insertOrderItem(orderId, 11, "三日月バーガー", 980, 3, 1);
		insertOrderItem(orderId, 21, "ポテト", 350, 1, 0);

		// 980×2 + 350 = 2310、税 210
		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items[0].quantity").value(3))
				.andExpect(jsonPath("$.data.orders[0].items[0].cancelledQuantity").value(1))
				.andExpect(jsonPath("$.data.orders[0].items[0].effectiveQuantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[0].amount").value(1960))
				.andExpect(jsonPath("$.data.totalAmount").value(2310))
				.andExpect(jsonPath("$.data.taxAmount").value(210));
	}

	@Test
	void 全数取消の明細も一覧に残し_金額0円で合計に含めない() throws Exception {
		long orderId = insertOrder(SESSION_ID, "2026-11-28 11:42:00");
		insertOrderItem(orderId, 11, "三日月バーガー", 980, 2, 2);
		insertOrderItem(orderId, 21, "ポテト", 350, 1, 0);

		// 350、税 floor(350×10÷110) = 31
		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items[*].dishId", contains(11, 21)))
				.andExpect(jsonPath("$.data.orders[0].items[0].cancelledQuantity").value(2))
				.andExpect(jsonPath("$.data.orders[0].items[0].effectiveQuantity").value(0))
				.andExpect(jsonPath("$.data.orders[0].items[0].amount").value(0))
				.andExpect(jsonPath("$.data.totalAmount").value(350))
				.andExpect(jsonPath("$.data.taxAmount").value(31));
	}

	@Test
	void すべて取り消された注文も一覧に残し_合計は0円() throws Exception {
		long orderId = insertOrder(SESSION_ID, "2026-11-28 11:42:00");
		insertOrderItem(orderId, 11, "三日月バーガー", 980, 1, 1);

		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains((int) orderId)))
				.andExpect(jsonPath("$.data.totalAmount").value(0))
				.andExpect(jsonPath("$.data.taxAmount").value(0));
	}

	// ---------------------------------------------------------------------
	// 他の利用セッション（US-07 受け入れ条件 3）
	// ---------------------------------------------------------------------

	@Test
	void 同じテーブルの前の利用セッションの注文は表示しない() throws Exception {
		insertTable(2, "A-2");
		// テーブル 2 の前の客（会計済み）と、今の客
		insertSession(2, 2, "PAID");
		insertSession(3, 2, "OPEN");
		long previous = insertOrder(2, "2026-11-28 11:00:00");
		insertOrderItem(previous, 11, "三日月バーガー", 980, 5, 0);
		long current = insertOrder(3, "2026-11-28 11:50:00");
		insertOrderItem(current, 21, "ポテト", 350, 1, 0);

		getHistory(3)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains((int) current)))
				.andExpect(jsonPath("$.data.totalAmount").value(350));
	}

	@Test
	void 他のテーブルの注文は表示しない() throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, "OPEN");
		long other = insertOrder(2, "2026-11-28 11:30:00");
		insertOrderItem(other, 31, "コーラ", 300, 4, 0);

		getHistory(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders", empty()))
				.andExpect(jsonPath("$.data.totalAmount").value(0));
	}

	@Test
	void 再開した利用セッションでは元の注文履歴を返す() throws Exception {
		// US-18：店舗側で直前の利用を再開すると、同じ利用セッションが利用中に戻る
		insertTable(2, "A-2");
		insertSession(2, 2, "PAID");
		long orderId = insertOrder(2, "2026-11-28 11:00:00");
		insertOrderItem(orderId, 11, "三日月バーガー", 980, 1, 0);
		jdbcTemplate.update("UPDATE table_sessions SET status = 'OPEN', closed_at = NULL WHERE id = 2");

		getHistory(2)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[*].orderId", contains((int) orderId)))
				.andExpect(jsonPath("$.data.totalAmount").value(980));
	}

	// ---------------------------------------------------------------------
	// セッショントークン（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@Test
	void セッショントークンが無ければ401() throws Exception {
		mockMvc.perform(get(ORDERS))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.data").value(nullValue()));
	}

	@ParameterizedTest
	@ValueSource(strings = { "unknown-session-token0", " ", "token00000000000000001" })
	void 存在しないセッショントークンなら401(String token) throws Exception {
		long orderId = insertOrder(SESSION_ID, "2026-11-28 11:42:00");
		insertOrderItem(orderId, 11, "三日月バーガー", 980, 1, 0);

		getHistory(token)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.data").value(nullValue()));
	}

	@ParameterizedTest
	@ValueSource(strings = { "PAID", "FORCE_CLOSED" })
	void 終了した利用セッションなら410で履歴を返さない(String sessionStatus) throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, sessionStatus);
		long orderId = insertOrder(2, "2026-11-28 11:00:00");
		insertOrderItem(orderId, 11, "三日月バーガー", 980, 1, 0);

		getHistory(2)
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("SESSION_CLOSED"))
				.andExpect(jsonPath("$.data").value(nullValue()));
	}

	@Test
	void 店舗のログインが無くても取得できる() throws Exception {
		getHistory(SESSION_ID).andExpect(status().isOk());
	}

	// ---------------------------------------------------------------------
	// テストデータ
	// ---------------------------------------------------------------------

	private ResultActions getHistory(long sessionId) throws Exception {
		return getHistory(sessionToken(sessionId));
	}

	private ResultActions getHistory(String token) throws Exception {
		return mockMvc.perform(get(ORDERS).header(SESSION_TOKEN_HEADER, token));
	}

	private long insertOrder(long sessionId, String orderedAt) {
		KeyHolder keyHolder = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement(
					"INSERT INTO orders (session_id, ordered_at) VALUES (?, ?)", new String[] { "id" });
			statement.setLong(1, sessionId);
			statement.setString(2, orderedAt);
			return statement;
		}, keyHolder);
		return keyHolder.getKey().longValue();
	}

	private long insertOrderItem(long orderId, long dishId, String dishName, int unitPrice, int quantity,
			int cancelledQuantity) {
		KeyHolder keyHolder = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			var statement = connection.prepareStatement("""
					INSERT INTO order_items (order_id, dish_id, dish_name, unit_price, quantity, cancelled_quantity)
					VALUES (?, ?, ?, ?, ?, ?)
					""", new String[] { "id" });
			statement.setLong(1, orderId);
			statement.setLong(2, dishId);
			statement.setString(3, dishName);
			statement.setInt(4, unitPrice);
			statement.setInt(5, quantity);
			statement.setInt(6, cancelledQuantity);
			return statement;
		}, keyHolder);
		return keyHolder.getKey().longValue();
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
