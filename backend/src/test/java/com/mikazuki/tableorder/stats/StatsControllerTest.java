package com.mikazuki.tableorder.stats;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.mikazuki.tableorder.MutableClock;
import com.mikazuki.tableorder.TestcontainersConfiguration;
import com.mikazuki.tableorder.config.ClockConfig;

import jakarta.servlet.http.Cookie;

/**
 * 売上統計画面（SC-S-07）の売上統計 API
 * （F-S-15、F-S-16、US-27〜US-29、API 詳細仕様 1.2、5.29〜5.31）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, StatsControllerTest.ClockTestConfig.class })
class StatsControllerTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";
	private static final String CSRF_COOKIE = "XSRF-TOKEN";
	private static final String CSRF_HEADER = "X-XSRF-TOKEN";
	private static final String SUMMARY = "/api/admin/stats/summary";
	private static final String POPULAR_DISHES = "/api/admin/stats/popular-dishes";
	private static final String HOURLY = "/api/admin/stats/hourly";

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
		jdbcTemplate.update("INSERT INTO categories (id, name, sort_order) VALUES (1, 'バーガー', 1)");
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		login();
	}

	// ---------------------------------------------------------------------
	// 認証（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = { SUMMARY, POPULAR_DISHES, HOURLY })
	void 未ログインでは統計を取得できない(String path) throws Exception {
		mockMvc.perform(get(path).param("from", "2026-11-28").param("to", "2026-11-28"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	// ---------------------------------------------------------------------
	// 期間の入力制約（API 詳細仕様 1.2、5.29）
	// ---------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = { SUMMARY, POPULAR_DISHES, HOURLY })
	void 開始日が無いと入力エラーになる(String path) throws Exception {
		mockMvc.perform(get(path).session(session).param("to", "2026-11-28"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("from"));
	}

	@ParameterizedTest
	@ValueSource(strings = { SUMMARY, POPULAR_DISHES, HOURLY })
	void 終了日が無いと入力エラーになる(String path) throws Exception {
		mockMvc.perform(get(path).session(session).param("from", "2026-11-28"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("to"));
	}

	@ParameterizedTest
	@ValueSource(strings = { SUMMARY, POPULAR_DISHES, HOURLY })
	void 開始日と終了日が無いと入力エラーになる(String path) throws Exception {
		mockMvc.perform(get(path).session(session))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "2026/11/28", "20261128", "2026-11-28T00:00:00", "2026-13-01", "2026-02-30", "abc",
			"" })
	void 開始日がYYYY_MM_DDの日付でないと入力エラーになる(String from) throws Exception {
		for (String path : new String[] { SUMMARY, POPULAR_DISHES, HOURLY }) {
			mockMvc.perform(get(path).session(session).param("from", from).param("to", "2026-11-28"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "2026/11/28", "2026-11-31", "abc", "" })
	void 終了日がYYYY_MM_DDの日付でないと入力エラーになる(String to) throws Exception {
		for (String path : new String[] { SUMMARY, POPULAR_DISHES, HOURLY }) {
			mockMvc.perform(get(path).session(session).param("from", "2026-11-28").param("to", to))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { SUMMARY, POPULAR_DISHES, HOURLY })
	void 開始日が終了日より後だと入力エラーになる(String path) throws Exception {
		mockMvc.perform(get(path).session(session).param("from", "2026-11-29").param("to", "2026-11-28"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields", hasSize(1)));
	}

	@ParameterizedTest
	@ValueSource(strings = { SUMMARY, POPULAR_DISHES, HOURLY })
	void 開始日と終了日が同じ日なら取得できる(String path) throws Exception {
		mockMvc.perform(get(path).session(session).param("from", "2026-11-28").param("to", "2026-11-28"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"));
	}

	// ---------------------------------------------------------------------
	// 売上の合計（US-27、API 詳細仕様 5.29）
	// ---------------------------------------------------------------------

	@Test
	void 売上が無い期間は各値が0になる() throws Exception {
		summary("2026-11-01", "2026-11-30")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.from").value("2026-11-01"))
				.andExpect(jsonPath("$.data.to").value("2026-11-30"))
				.andExpect(jsonPath("$.data.totalSales").value(0))
				.andExpect(jsonPath("$.data.sessionCount").value(0))
				.andExpect(jsonPath("$.data.guestTotal").value(0))
				.andExpect(jsonPath("$.data.averageSpendPerGuest").value(0));
	}

	@Test
	void 会計済みのセッションの売上合計と組数と客数を返す() throws Exception {
		insertDish(1, 500);
		insertDish(2, 300);
		// セッション 10：2 人。500 × 2 + 300 × 1 = 1300
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 500, 2, 0);
		insertOrderItem(100, 2, "商品2", 300, 1, 0);
		// セッション 11：3 人。2 回の注文。500 × 1 + 300 × 3 = 1400
		insertClosedSession(11, 2, 3, "PAID", "2026-11-28 20:00:00");
		insertOrder(110, 11, "2026-11-28 19:00:00");
		insertOrderItem(110, 1, "商品1", 500, 1, 0);
		insertOrder(111, 11, "2026-11-28 19:30:00");
		insertOrderItem(111, 2, "商品2", 300, 3, 0);

		summary("2026-11-28", "2026-11-28")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.from").value("2026-11-28"))
				.andExpect(jsonPath("$.data.to").value("2026-11-28"))
				.andExpect(jsonPath("$.data.totalSales").value(2700))
				.andExpect(jsonPath("$.data.sessionCount").value(2))
				.andExpect(jsonPath("$.data.guestTotal").value(5))
				.andExpect(jsonPath("$.data.averageSpendPerGuest").value(540));
	}

	@Test
	void 客単価は小数点以下を切り捨てる() throws Exception {
		insertDish(1, 1000);
		// 1000 ÷ 3 = 333.33…
		insertClosedSession(10, 1, 3, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 1000, 1, 0);

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(1000))
				.andExpect(jsonPath("$.data.guestTotal").value(3))
				.andExpect(jsonPath("$.data.averageSpendPerGuest").value(333));
	}

	@Test
	void 客単価は切り上げにならない() throws Exception {
		insertDish(1, 999);
		// 999 ÷ 2 = 499.5
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 999, 1, 0);

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.averageSpendPerGuest").value(499));
	}

	@Test
	void 強制クローズと再開中のセッションは集計しない() throws Exception {
		insertDish(1, 500);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 500, 1, 0);
		// 強制クローズ
		insertClosedSession(11, 1, 4, "FORCE_CLOSED", "2026-11-28 13:00:00");
		insertOrder(110, 11, "2026-11-28 12:30:00");
		insertOrderItem(110, 1, "商品1", 500, 5, 0);
		// 利用中（再開中を含む）
		insertOpenSession(12, 2, 3, "2026-11-28 11:00:00");
		insertOrder(120, 12, "2026-11-28 11:30:00");
		insertOrderItem(120, 1, "商品1", 500, 7, 0);

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(500))
				.andExpect(jsonPath("$.data.sessionCount").value(1))
				.andExpect(jsonPath("$.data.guestTotal").value(2))
				.andExpect(jsonPath("$.data.averageSpendPerGuest").value(250));
	}

	@Test
	void 取り消した数量は売上に含めない() throws Exception {
		insertDish(1, 500);
		insertDish(2, 300);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		// 3 個のうち 1 個を取消：500 × 2
		insertOrderItem(100, 1, "商品1", 500, 3, 1);
		// すべて取消
		insertOrderItem(100, 2, "商品2", 300, 2, 2);

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(1000))
				.andExpect(jsonPath("$.data.sessionCount").value(1))
				.andExpect(jsonPath("$.data.guestTotal").value(2))
				.andExpect(jsonPath("$.data.averageSpendPerGuest").value(500));
	}

	@Test
	void 注文が無い会計済みのセッションも組数と客数に含める() throws Exception {
		insertDish(1, 600);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 600, 1, 0);
		// 注文なし
		insertClosedSession(11, 2, 1, "PAID", "2026-11-28 13:00:00");
		// すべて取消した注文だけ
		insertClosedSession(12, 1, 3, "PAID", "2026-11-28 14:00:00");
		insertOrder(120, 12, "2026-11-28 13:30:00");
		insertOrderItem(120, 1, "商品1", 600, 2, 2);

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(600))
				.andExpect(jsonPath("$.data.sessionCount").value(3))
				.andExpect(jsonPath("$.data.guestTotal").value(6))
				.andExpect(jsonPath("$.data.averageSpendPerGuest").value(100));
	}

	@Test
	void 注文時点の単価で集計し現在の商品価格は使わない() throws Exception {
		// 現在の価格は 800。注文時点は 500
		insertDish(1, 800);
		insertClosedSession(10, 1, 1, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 500, 2, 0);

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(1000));
	}

	@Test
	void 開始日の0時から終了日の終わりまでを集計する() throws Exception {
		insertDish(1, 100);
		// 期間の直前・直後は含めない
		insertPaidSessionWithSales(10, 2, "2026-11-26 23:59:59", 1);
		insertPaidSessionWithSales(11, 2, "2026-11-27 00:00:00", 10);
		insertPaidSessionWithSales(12, 2, "2026-11-28 12:00:00", 100);
		insertPaidSessionWithSales(13, 2, "2026-11-29 23:59:59", 1000);
		insertPaidSessionWithSales(14, 2, "2026-11-30 00:00:00", 10000);

		summary("2026-11-27", "2026-11-29")
				.andExpect(jsonPath("$.data.totalSales").value(111000))
				.andExpect(jsonPath("$.data.sessionCount").value(3))
				.andExpect(jsonPath("$.data.guestTotal").value(6));
	}

	@Test
	void 会計した日時で期間を判定し開始や注文の日時は使わない() throws Exception {
		insertDish(1, 100);
		// 前日に始まり、日付が変わってから会計した
		insertClosedSession(10, 1, 2, "PAID", "2026-11-27 22:00:00", "2026-11-28 00:30:00");
		insertOrder(100, 10, "2026-11-27 22:10:00");
		insertOrderItem(100, 1, "商品1", 100, 3, 0);

		summary("2026-11-27", "2026-11-27")
				.andExpect(jsonPath("$.data.totalSales").value(0))
				.andExpect(jsonPath("$.data.sessionCount").value(0));
		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(300))
				.andExpect(jsonPath("$.data.sessionCount").value(1))
				.andExpect(jsonPath("$.data.guestTotal").value(2));
	}

	@Test
	void 月をまたぐ期間と年をまたぐ期間を集計できる() throws Exception {
		insertDish(1, 100);
		insertPaidSessionWithSales(10, 1, "2026-11-30 21:00:00", 1);
		insertPaidSessionWithSales(11, 1, "2026-12-01 01:00:00", 2);
		insertPaidSessionWithSales(12, 1, "2026-12-31 23:00:00", 4);
		insertPaidSessionWithSales(13, 1, "2027-01-01 00:00:00", 8);

		summary("2026-11-30", "2026-12-01")
				.andExpect(jsonPath("$.data.totalSales").value(300))
				.andExpect(jsonPath("$.data.sessionCount").value(2));
		summary("2026-12-31", "2027-01-01")
				.andExpect(jsonPath("$.data.totalSales").value(1200))
				.andExpect(jsonPath("$.data.sessionCount").value(2));
	}

	// ---------------------------------------------------------------------
	// 会計・強制クローズ・再開と売上統計（US-16、US-17、US-18、US-27）
	// ---------------------------------------------------------------------

	@Test
	void 会計済みにしたセッションは会計した日時の日付と時間帯で集計される() throws Exception {
		insertDish(1, 500);
		insertOpenSession(10, 1, 2, "2026-11-28 22:00:00");
		insertOrder(100, 10, "2026-11-28 22:10:00");
		insertOrderItem(100, 1, "商品1", 500, 3, 0);

		// 2026-11-28 23:30（Asia/Tokyo）に会計する
		clock.setInstant(Instant.parse("2026-11-28T14:30:00Z"));
		postWithCsrf("/api/admin/sessions/10/checkout").andExpect(status().isOk());

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(1500))
				.andExpect(jsonPath("$.data.sessionCount").value(1))
				.andExpect(jsonPath("$.data.guestTotal").value(2))
				.andExpect(jsonPath("$.data.averageSpendPerGuest").value(750));
		summary("2026-11-29", "2026-11-29")
				.andExpect(jsonPath("$.data.sessionCount").value(0));
		hourly("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.hours[23].totalSales").value(1500))
				.andExpect(jsonPath("$.data.hours[23].sessionCount").value(1))
				.andExpect(jsonPath("$.data.hours[14].totalSales").value(0));
	}

	@Test
	void 強制クローズしたセッションは集計されない() throws Exception {
		insertDish(1, 500);
		insertOpenSession(10, 1, 2, "2026-11-28 11:00:00");
		insertOrder(100, 10, "2026-11-28 11:10:00");
		insertOrderItem(100, 1, "商品1", 500, 3, 0);

		postWithCsrf("/api/admin/sessions/10/force-close").andExpect(status().isOk());

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(0))
				.andExpect(jsonPath("$.data.sessionCount").value(0))
				.andExpect(jsonPath("$.data.guestTotal").value(0));
		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.byQuantity", hasSize(0)));
	}

	@Test
	void 会計済みのセッションを再開すると再び会計するまで集計されない() throws Exception {
		insertDish(1, 500);
		insertOpenSession(10, 1, 2, "2026-11-28 11:00:00");
		insertOrder(100, 10, "2026-11-28 11:10:00");
		insertOrderItem(100, 1, "商品1", 500, 3, 0);
		postWithCsrf("/api/admin/sessions/10/checkout").andExpect(status().isOk());
		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(1500));

		// 再開した
		clock.setInstant(Instant.parse("2026-11-28T03:05:00Z"));
		postWithCsrf("/api/admin/tables/1/reopen-last-session").andExpect(status().isOk());

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(0))
				.andExpect(jsonPath("$.data.sessionCount").value(0))
				.andExpect(jsonPath("$.data.guestTotal").value(0));
		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.byQuantity", hasSize(0)))
				.andExpect(jsonPath("$.data.byAmount", hasSize(0)));
		hourly("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.hours[*].sessionCount", everyItem(is(0))));

		// 翌日の 0 時 10 分（Asia/Tokyo）に会計し直すと、会計し直した日時で集計される
		clock.setInstant(Instant.parse("2026-11-28T15:10:00Z"));
		// ログインの有効期限（12 時間）を過ぎるため、ログインし直す
		login();
		postWithCsrf("/api/admin/sessions/10/checkout").andExpect(status().isOk());

		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.sessionCount").value(0));
		summary("2026-11-29", "2026-11-29")
				.andExpect(jsonPath("$.data.totalSales").value(1500))
				.andExpect(jsonPath("$.data.sessionCount").value(1))
				.andExpect(jsonPath("$.data.guestTotal").value(2));
		hourly("2026-11-29", "2026-11-29")
				.andExpect(jsonPath("$.data.hours[0].totalSales").value(1500))
				.andExpect(jsonPath("$.data.hours[0].sessionCount").value(1));
	}

	// ---------------------------------------------------------------------
	// 人気商品（US-28、API 詳細仕様 5.30）
	// ---------------------------------------------------------------------

	@Test
	void 対象が無いときは両方の順位が空の配列になる() throws Exception {
		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.byQuantity", hasSize(0)))
				.andExpect(jsonPath("$.data.byAmount", hasSize(0)));
	}

	@Test
	void 商品ごとに有効数量と金額を集計して数量順と金額順に並べる() throws Exception {
		insertDish(1, 200);
		insertDish(2, 1000);
		insertDish(3, 500);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "ポテト", 200, 3, 0);
		insertOrderItem(100, 2, "ステーキバーガー", 1000, 1, 0);
		insertClosedSession(11, 2, 2, "PAID", "2026-11-28 13:00:00");
		insertOrder(110, 11, "2026-11-28 12:00:00");
		insertOrderItem(110, 1, "ポテト", 200, 2, 0);
		insertOrderItem(110, 3, "チーズバーガー", 500, 2, 0);
		insertOrder(111, 11, "2026-11-28 12:30:00");
		insertOrderItem(111, 2, "ステーキバーガー", 1000, 1, 0);
		// ポテト：5 個 1000 円、ステーキバーガー：2 個 2000 円、チーズバーガー：2 個 1000 円

		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.byQuantity", hasSize(3)))
				.andExpect(jsonPath("$.data.byQuantity[*].rank").value(contains(1, 2, 3)))
				.andExpect(jsonPath("$.data.byQuantity[*].dishId").value(contains(1, 2, 3)))
				.andExpect(jsonPath("$.data.byQuantity[0].dishName").value("ポテト"))
				.andExpect(jsonPath("$.data.byQuantity[0].quantity").value(5))
				.andExpect(jsonPath("$.data.byQuantity[0].amount").value(1000))
				.andExpect(jsonPath("$.data.byQuantity[1].dishName").value("ステーキバーガー"))
				.andExpect(jsonPath("$.data.byQuantity[1].quantity").value(2))
				.andExpect(jsonPath("$.data.byQuantity[1].amount").value(2000))
				.andExpect(jsonPath("$.data.byQuantity[2].dishName").value("チーズバーガー"))
				.andExpect(jsonPath("$.data.byQuantity[2].quantity").value(2))
				.andExpect(jsonPath("$.data.byQuantity[2].amount").value(1000))
				.andExpect(jsonPath("$.data.byAmount", hasSize(3)))
				.andExpect(jsonPath("$.data.byAmount[*].rank").value(contains(1, 2, 3)))
				.andExpect(jsonPath("$.data.byAmount[0].dishId").value(2))
				.andExpect(jsonPath("$.data.byAmount[0].dishName").value("ステーキバーガー"))
				.andExpect(jsonPath("$.data.byAmount[0].quantity").value(2))
				.andExpect(jsonPath("$.data.byAmount[0].amount").value(2000));
	}

	@Test
	void 取り消した数量を除きすべて取り消した商品は順位に含めない() throws Exception {
		insertDish(1, 500);
		insertDish(2, 300);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 500, 5, 2);
		insertOrderItem(100, 2, "商品2", 300, 4, 4);

		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.byQuantity", hasSize(1)))
				.andExpect(jsonPath("$.data.byQuantity[0].dishId").value(1))
				.andExpect(jsonPath("$.data.byQuantity[0].quantity").value(3))
				.andExpect(jsonPath("$.data.byQuantity[0].amount").value(1500))
				.andExpect(jsonPath("$.data.byAmount", hasSize(1)))
				.andExpect(jsonPath("$.data.byAmount[0].dishId").value(1));
	}

	@Test
	void 会計済みで期間内のセッションの明細だけを集計する() throws Exception {
		insertDish(1, 100);
		insertDish(2, 100);
		insertDish(3, 100);
		insertDish(4, 100);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 100, 1, 0);
		insertClosedSession(11, 1, 2, "FORCE_CLOSED", "2026-11-28 13:00:00");
		insertOrder(110, 11, "2026-11-28 12:30:00");
		insertOrderItem(110, 2, "商品2", 100, 5, 0);
		insertOpenSession(12, 2, 2, "2026-11-28 11:00:00");
		insertOrder(120, 12, "2026-11-28 11:30:00");
		insertOrderItem(120, 3, "商品3", 100, 5, 0);
		insertClosedSession(13, 1, 2, "PAID", "2026-11-29 00:00:00");
		insertOrder(130, 13, "2026-11-28 23:00:00");
		insertOrderItem(130, 4, "商品4", 100, 5, 0);

		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.byQuantity", hasSize(1)))
				.andExpect(jsonPath("$.data.byQuantity[0].dishId").value(1))
				.andExpect(jsonPath("$.data.byQuantity[0].quantity").value(1))
				.andExpect(jsonPath("$.data.byAmount", hasSize(1)))
				.andExpect(jsonPath("$.data.byAmount[0].dishId").value(1));
	}

	@Test
	void 単価が途中で変わった商品は注文時点の単価で金額を合計する() throws Exception {
		insertDish(1, 600);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 500, 2, 0);
		insertClosedSession(11, 1, 2, "PAID", "2026-11-28 18:00:00");
		insertOrder(110, 11, "2026-11-28 17:00:00");
		insertOrderItem(110, 1, "商品1", 600, 3, 0);

		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.byQuantity", hasSize(1)))
				.andExpect(jsonPath("$.data.byQuantity[0].quantity").value(5))
				.andExpect(jsonPath("$.data.byQuantity[0].amount").value(2800));
	}

	@Test
	void 商品名はその期間で最も新しい明細の名前になる() throws Exception {
		insertDish(1, 500);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-27 12:00:00");
		insertOrder(100, 10, "2026-11-27 11:00:00");
		insertOrderItem(100, 1, "旧バーガー", 500, 1, 0);
		insertClosedSession(11, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(110, 11, "2026-11-28 11:00:00");
		insertOrderItem(110, 1, "新バーガー", 500, 1, 0);
		// 期間外のさらに新しい名前は使わない
		insertClosedSession(12, 1, 2, "PAID", "2026-11-29 12:00:00");
		insertOrder(120, 12, "2026-11-29 11:00:00");
		insertOrderItem(120, 1, "期間外バーガー", 500, 1, 0);

		popularDishes("2026-11-27", "2026-11-28")
				.andExpect(jsonPath("$.data.byQuantity", hasSize(1)))
				.andExpect(jsonPath("$.data.byQuantity[0].dishName").value("新バーガー"))
				.andExpect(jsonPath("$.data.byQuantity[0].quantity").value(2))
				.andExpect(jsonPath("$.data.byAmount[0].dishName").value("新バーガー"));
		popularDishes("2026-11-27", "2026-11-27")
				.andExpect(jsonPath("$.data.byQuantity[0].dishName").value("旧バーガー"));
	}

	@Test
	void 削除した商品も注文時点の名前で順位に残る() throws Exception {
		insertDish(1, 500);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "期間限定バーガー", 500, 2, 0);
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE, name = '別の名前' WHERE id = 1");

		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.byQuantity", hasSize(1)))
				.andExpect(jsonPath("$.data.byQuantity[0].dishId").value(1))
				.andExpect(jsonPath("$.data.byQuantity[0].dishName").value("期間限定バーガー"))
				.andExpect(jsonPath("$.data.byQuantity[0].quantity").value(2))
				.andExpect(jsonPath("$.data.byQuantity[0].amount").value(1000));
	}

	@Test
	void 数量が同じときは金額の降順でそれも同じなら商品名の昇順になる() throws Exception {
		insertDish(1, 100);
		insertDish(2, 300);
		insertDish(3, 100);
		insertDish(4, 100);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		// すべて 2 個。商品 2 は 600 円、他は 200 円
		insertOrderItem(100, 1, "C", 100, 2, 0);
		insertOrderItem(100, 2, "D", 300, 2, 0);
		insertOrderItem(100, 3, "A", 100, 2, 0);
		insertOrderItem(100, 4, "B", 100, 2, 0);

		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.byQuantity[*].dishName").value(contains("D", "A", "B", "C")))
				.andExpect(jsonPath("$.data.byQuantity[*].rank").value(contains(1, 2, 3, 4)));
	}

	@Test
	void 金額が同じときは商品名の昇順になる() throws Exception {
		insertDish(1, 100);
		insertDish(2, 200);
		insertDish(3, 50);
		insertDish(4, 300);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		// 商品 1〜3 は 400 円、商品 4 は 900 円
		insertOrderItem(100, 1, "Z", 100, 4, 0);
		insertOrderItem(100, 2, "X", 200, 2, 0);
		insertOrderItem(100, 3, "Y", 50, 8, 0);
		insertOrderItem(100, 4, "W", 300, 3, 0);

		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.byAmount[*].dishName").value(contains("W", "X", "Y", "Z")))
				.andExpect(jsonPath("$.data.byAmount[*].amount").value(contains(900, 400, 400, 400)))
				.andExpect(jsonPath("$.data.byAmount[*].rank").value(contains(1, 2, 3, 4)))
				// 数量順：Y 8 個、Z 4 個、W 3 個、X 2 個
				.andExpect(jsonPath("$.data.byQuantity[*].dishName").value(contains("Y", "Z", "W", "X")));
	}

	@Test
	void 順位はそれぞれ上位10商品までになる() throws Exception {
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:00:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		// 商品 i は i 個、単価は (13 - i) × 100 円。数量順は 12, 11, …、金額順は 6, 7, 5, 8, …
		for (int i = 1; i <= 12; i++) {
			int price = (13 - i) * 100;
			insertDish(i, price);
			insertOrderItem(100, i, String.format("商品%02d", i), price, i, 0);
		}

		popularDishes("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.byQuantity", hasSize(10)))
				.andExpect(jsonPath("$.data.byQuantity[*].rank")
						.value(contains(IntStream.rangeClosed(1, 10).boxed().toArray())))
				.andExpect(jsonPath("$.data.byQuantity[*].dishId")
						.value(contains(12, 11, 10, 9, 8, 7, 6, 5, 4, 3)))
				.andExpect(jsonPath("$.data.byAmount", hasSize(10)))
				.andExpect(jsonPath("$.data.byAmount[*].rank")
						.value(contains(IntStream.rangeClosed(1, 10).boxed().toArray())))
				// 金額：6→4200、7→4200、5→4000、8→4000、4→3600、9→3600、3→3000、10→3000、2→2200、11→2200、1→1200、12→1200
				// 同額は商品名の昇順
				.andExpect(jsonPath("$.data.byAmount[*].dishId")
						.value(contains(6, 7, 5, 8, 4, 9, 3, 10, 2, 11)));
	}

	// ---------------------------------------------------------------------
	// 時間帯別売上（US-29、API 詳細仕様 5.31）
	// ---------------------------------------------------------------------

	@Test
	void 売上が無い期間は0時から23時までの24件をすべて0で返す() throws Exception {
		hourly("2026-11-28", "2026-11-28")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.from").value("2026-11-28"))
				.andExpect(jsonPath("$.data.to").value("2026-11-28"))
				.andExpect(jsonPath("$.data.hours", hasSize(24)))
				.andExpect(jsonPath("$.data.hours[*].hour")
						.value(contains(IntStream.range(0, 24).boxed().toArray())))
				.andExpect(jsonPath("$.data.hours[*].totalSales", everyItem(is(0))))
				.andExpect(jsonPath("$.data.hours[*].sessionCount", everyItem(is(0))));
	}

	@Test
	void 会計した時刻の時ごとに売上と組数を集計する() throws Exception {
		insertDish(1, 100);
		insertPaidSessionWithSales(10, 2, "2026-11-28 00:00:00", 1);
		insertPaidSessionWithSales(11, 2, "2026-11-28 12:00:00", 2);
		insertPaidSessionWithSales(12, 2, "2026-11-28 12:59:59", 3);
		insertPaidSessionWithSales(13, 2, "2026-11-28 13:00:00", 4);
		insertPaidSessionWithSales(14, 2, "2026-11-28 23:59:59", 5);
		// 注文なしの会計済み
		insertClosedSession(15, 1, 1, "PAID", "2026-11-28 18:30:00");

		MvcResult result = hourly("2026-11-28", "2026-11-28")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.hours", hasSize(24)))
				.andExpect(jsonPath("$.data.hours[0].hour").value(0))
				.andExpect(jsonPath("$.data.hours[0].totalSales").value(100))
				.andExpect(jsonPath("$.data.hours[0].sessionCount").value(1))
				.andExpect(jsonPath("$.data.hours[12].hour").value(12))
				.andExpect(jsonPath("$.data.hours[12].totalSales").value(500))
				.andExpect(jsonPath("$.data.hours[12].sessionCount").value(2))
				.andExpect(jsonPath("$.data.hours[13].totalSales").value(400))
				.andExpect(jsonPath("$.data.hours[13].sessionCount").value(1))
				.andExpect(jsonPath("$.data.hours[18].totalSales").value(0))
				.andExpect(jsonPath("$.data.hours[18].sessionCount").value(1))
				.andExpect(jsonPath("$.data.hours[23].hour").value(23))
				.andExpect(jsonPath("$.data.hours[23].totalSales").value(500))
				.andExpect(jsonPath("$.data.hours[23].sessionCount").value(1))
				.andExpect(jsonPath("$.data.hours[11].totalSales").value(0))
				.andExpect(jsonPath("$.data.hours[11].sessionCount").value(0))
				.andReturn();

		// 時間帯の合計は売上の合計と一致する
		int hourlyTotal = JsonPath
				.<List<Integer>>read(result.getResponse().getContentAsString(), "$.data.hours[*].totalSales")
				.stream().mapToInt(Integer::intValue).sum();
		summary("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.totalSales").value(hourlyTotal))
				.andExpect(jsonPath("$.data.sessionCount").value(6));
	}

	@Test
	void 複数日の期間は同じ時間帯の売上を合計する() throws Exception {
		insertDish(1, 100);
		insertPaidSessionWithSales(10, 2, "2026-11-27 19:10:00", 1);
		insertPaidSessionWithSales(11, 2, "2026-11-28 19:50:00", 2);
		insertPaidSessionWithSales(12, 2, "2026-11-29 19:00:00", 4);
		// 期間外
		insertPaidSessionWithSales(13, 2, "2026-11-26 19:00:00", 8);
		insertPaidSessionWithSales(14, 2, "2026-11-30 19:00:00", 16);

		hourly("2026-11-27", "2026-11-29")
				.andExpect(jsonPath("$.data.from").value("2026-11-27"))
				.andExpect(jsonPath("$.data.to").value("2026-11-29"))
				.andExpect(jsonPath("$.data.hours[19].totalSales").value(700))
				.andExpect(jsonPath("$.data.hours[19].sessionCount").value(3));
	}

	@Test
	void 時間帯別売上は強制クローズと利用中と取消を含めない() throws Exception {
		insertDish(1, 100);
		insertClosedSession(10, 1, 2, "PAID", "2026-11-28 12:10:00");
		insertOrder(100, 10, "2026-11-28 11:00:00");
		insertOrderItem(100, 1, "商品1", 100, 5, 2);
		insertClosedSession(11, 1, 2, "FORCE_CLOSED", "2026-11-28 12:20:00");
		insertOrder(110, 11, "2026-11-28 12:00:00");
		insertOrderItem(110, 1, "商品1", 100, 5, 0);
		insertOpenSession(12, 2, 2, "2026-11-28 12:00:00");
		insertOrder(120, 12, "2026-11-28 12:05:00");
		insertOrderItem(120, 1, "商品1", 100, 5, 0);

		hourly("2026-11-28", "2026-11-28")
				.andExpect(jsonPath("$.data.hours[12].totalSales").value(300))
				.andExpect(jsonPath("$.data.hours[12].sessionCount").value(1));
	}

	// ---------------------------------------------------------------------
	// ヘルパー
	// ---------------------------------------------------------------------

	private ResultActions summary(String from, String to) throws Exception {
		return mockMvc.perform(get(SUMMARY).session(session).param("from", from).param("to", to));
	}

	private ResultActions popularDishes(String from, String to) throws Exception {
		return mockMvc.perform(get(POPULAR_DISHES).session(session).param("from", from).param("to", to));
	}

	private ResultActions hourly(String from, String to) throws Exception {
		return mockMvc.perform(get(HOURLY).session(session).param("from", from).param("to", to));
	}

	private ResultActions postWithCsrf(String path) throws Exception {
		return mockMvc.perform(post(path).session(session).cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue()));
	}

	private void insertTable(long id, String name) {
		jdbcTemplate.update("INSERT INTO dining_tables (id, name, table_token, deleted) VALUES (?, ?, ?, FALSE)",
				id, name, String.format("token%017d", id));
	}

	private void insertDish(long id, int price) {
		jdbcTemplate.update("INSERT INTO dishes (id, category_id, name, price, sort_order) VALUES (?, 1, ?, ?, ?)",
				id, "商品" + id, price, id);
	}

	private void insertOpenSession(long id, long tableId, int guestCount, String startedAt) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, ?, 'OPEN', FALSE, ?, NULL)
				""", id, sessionToken(id), tableId, guestCount, startedAt);
	}

	/** 会計済み・強制クローズのセッション。開始は終了の 1 時間前とする */
	private void insertClosedSession(long id, long tableId, int guestCount, String status, String closedAt) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, ?, ?, FALSE, TIMESTAMPADD(HOUR, -1, ?), ?)
				""", id, sessionToken(id), tableId, guestCount, status, closedAt, closedAt);
	}

	private void insertClosedSession(long id, long tableId, int guestCount, String status, String startedAt,
			String closedAt) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, ?, ?, FALSE, ?, ?)
				""", id, sessionToken(id), tableId, guestCount, status, startedAt, closedAt);
	}

	/** 商品 1（単価 100 円）を quantity 個注文した会計済みのセッション。注文 ID はセッション ID × 10 */
	private void insertPaidSessionWithSales(long id, int guestCount, String closedAt, int quantity) {
		insertClosedSession(id, 1, guestCount, "PAID", closedAt);
		jdbcTemplate.update("INSERT INTO orders (id, session_id, ordered_at) VALUES (?, ?, TIMESTAMPADD(MINUTE, -30, ?))",
				id * 10, id, closedAt);
		insertOrderItem(id * 10, 1, "商品1", 100, quantity, 0);
	}

	private static String sessionToken(long id) {
		return String.format("session%015d", id);
	}

	private void insertOrder(long id, long sessionId, String orderedAt) {
		jdbcTemplate.update("INSERT INTO orders (id, session_id, ordered_at) VALUES (?, ?, ?)", id, sessionId,
				orderedAt);
	}

	private void insertOrderItem(long orderId, long dishId, String dishName, int unitPrice, int quantity,
			int cancelledQuantity) {
		jdbcTemplate.update("""
				INSERT INTO order_items (order_id, dish_id, dish_name, unit_price, quantity, cancelled_quantity)
				VALUES (?, ?, ?, ?, ?, ?)
				""", orderId, dishId, dishName, unitPrice, quantity, cancelledQuantity);
	}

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
