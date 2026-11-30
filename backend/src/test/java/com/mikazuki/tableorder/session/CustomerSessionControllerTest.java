package com.mikazuki.tableorder.session;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.mikazuki.tableorder.MutableClock;
import com.mikazuki.tableorder.TestcontainersConfiguration;
import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.dashboard.DashboardTableResponse;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.table.TableDisplayStatus;

import jakarta.servlet.http.Cookie;

/**
 * QR コードの読み取り先と人数入力画面（SC-C-01）で使う顧客 API。
 * テーブルの状態の取得（US-01、API 詳細仕様 4.1）、利用の開始と参加（US-01、US-02、US-09、4.2）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, CustomerSessionControllerTest.ClockTestConfig.class })
class CustomerSessionControllerTest {

	private static final String BASE = "/api/customer/tables/";
	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";
	private static final String CSRF_COOKIE = "XSRF-TOKEN";
	private static final String CSRF_HEADER = "X-XSRF-TOKEN";
	/** 2026-11-28 12:00:00.789（Asia/Tokyo）。ミリ秒は開始日時を秒にそろえることの確認に使う */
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

	@Autowired
	private CustomerSessionService customerSessionService;

	@MockitoSpyBean
	private RealtimePublisher realtimePublisher;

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
		jdbcTemplate.update(
				"UPDATE admin_account SET failed_login_count = 0, locked_until = NULL, lock_count = 0 WHERE id = 1");
	}

	// ---------------------------------------------------------------------
	// テーブルの状態（API 詳細仕様 4.1）
	// ---------------------------------------------------------------------

	@Test
	void 空席のテーブルはテーブル名と空席を返す() throws Exception {
		insertTable(1, "A-1");

		getTable(tableToken(1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("OK"))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"));
	}

	@Test
	void テーブルの状態はテーブル名と表示状態だけを返す() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		MvcResult result = getTable(tableToken(1)).andExpect(status().isOk()).andReturn();

		// テーブル ID やセッショントークンなど、他の端末の利用に関わる値を出さない（API 詳細仕様 1.1）
		Map<String, Object> data = JsonPath.read(result.getResponse().getContentAsString(), "$.data");
		assertThat(data).containsOnlyKeys("tableName", "displayStatus");
	}

	@Test
	void 利用中のテーブルは利用中を返す() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, false);

		getTable(tableToken(1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.displayStatus").value("IN_USE"));
	}

	@Test
	void 会計待ちのテーブルは会計待ちを返す() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 2, true);

		getTable(tableToken(1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.displayStatus").value("CHECKOUT_REQUESTED"));
	}

	@Test
	void 終了済みのセッションしか無いテーブルは空席を返す() throws Exception {
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID");
		insertClosedSession(31, 1, "FORCE_CLOSED");

		getTable(tableToken(1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"));
	}

	@Test
	void 他のテーブルの利用は状態に影響しない() throws Exception {
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		insertOpenSession(30, 2, 2, true);

		getTable(tableToken(1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"));
	}

	@Test
	void 存在しないテーブルトークンは無効なQRコード() throws Exception {
		insertTable(1, "A-1");

		getTable("unknowntoken0000000000")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INVALID_TABLE_TOKEN"))
				.andExpect(jsonPath("$.message").value("この QR コードは無効です。店員にお声がけください"))
				.andExpect(jsonPath("$.data").isEmpty());
	}

	@Test
	void 再発行前の古いテーブルトークンは無効なQRコード() throws Exception {
		insertTable(1, "A-1");
		String oldToken = tableToken(1);
		jdbcTemplate.update("UPDATE dining_tables SET table_token = 'regeneratedtoken000001' WHERE id = 1");

		getTable(oldToken)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INVALID_TABLE_TOKEN"));
		getTable("regeneratedtoken000001")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tableName").value("A-1"));
	}

	@Test
	void 削除したテーブルのトークンは無効なQRコード() throws Exception {
		insertTable(1, "A-1");
		jdbcTemplate.update("UPDATE dining_tables SET deleted = TRUE WHERE id = 1");

		getTable(tableToken(1))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INVALID_TABLE_TOKEN"));
	}

	@Test
	void テーブルトークンは大文字と小文字を区別する() throws Exception {
		insertTable(1, "A-1");

		getTable(tableToken(1).toUpperCase())
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INVALID_TABLE_TOKEN"));
	}

	@Test
	void テーブルの状態の取得は店舗のログインが無くても使える() throws Exception {
		insertTable(1, "A-1");

		// Cookie もセッショントークンも付けない
		mockMvc.perform(get(BASE + tableToken(1)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"));
	}

	// ---------------------------------------------------------------------
	// 利用の開始（API 詳細仕様 4.2、US-01）
	// ---------------------------------------------------------------------

	@Test
	void 空席のテーブルで人数を指定すると利用を開始する() throws Exception {
		insertTable(1, "A-1");

		startSession(tableToken(1), "{\"guestCount\":2}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("利用を開始しました"))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.guestCount").value(2))
				.andExpect(jsonPath("$.data.displayStatus").value("IN_USE"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.result").value("START"));
	}

	@Test
	void 利用を開始するとOPENのセッションを保存する() throws Exception {
		insertTable(1, "A-1");

		String sessionToken = startAndGetToken(tableToken(1), 3);

		assertThat(jdbcTemplate.queryForList("""
				SELECT table_id, guest_count, status, checkout_requested, closed_at
				FROM table_sessions WHERE session_token = ?
				""", sessionToken))
				.singleElement()
				.satisfies(row -> {
					assertThat(((Number) row.get("table_id")).longValue()).isEqualTo(1);
					assertThat(row.get("guest_count")).isEqualTo(3);
					assertThat(row.get("status")).isEqualTo("OPEN");
					assertThat(row.get("checkout_requested")).isEqualTo(false);
					assertThat(row.get("closed_at")).isNull();
				});
	}

	@Test
	void 開始日時は現在時刻を秒までにそろえて返し保存する() throws Exception {
		insertTable(1, "A-1");

		MvcResult result = startSession(tableToken(1), "{\"guestCount\":2}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.startedAt").value("2026-11-28T12:00:00+09:00"))
				.andReturn();

		String sessionToken = JsonPath.read(result.getResponse().getContentAsString(), "$.data.sessionToken");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT DATE_FORMAT(started_at, '%Y-%m-%d %H:%i:%s') FROM table_sessions WHERE session_token = ?",
				String.class, sessionToken)).isEqualTo("2026-11-28 12:00:00");
	}

	@Test
	void セッショントークンは推測できない22文字でセッションごとに異なる() throws Exception {
		insertTable(1, "A-1");
		insertTable(2, "A-2");

		String first = startAndGetToken(tableToken(1), 2);
		String second = startAndGetToken(tableToken(2), 2);

		// Base64URL（パディングなし）の 22 文字（技術設計書 7.1）
		assertThat(first).matches("[A-Za-z0-9_-]{22}");
		assertThat(second).matches("[A-Za-z0-9_-]{22}");
		assertThat(first).isNotEqualTo(second);
		// テーブルトークンを使い回さない
		assertThat(first).isNotEqualTo(tableToken(1));
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 20 })
	void 人数は1名から20名まで指定できる(int guestCount) throws Exception {
		insertTable(1, "A-1");

		startSession(tableToken(1), "{\"guestCount\":" + guestCount + "}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.guestCount").value(guestCount))
				.andExpect(jsonPath("$.data.result").value("START"));
	}

	@ParameterizedTest
	@ValueSource(ints = { 0, 21, -1, 100 })
	void 人数が範囲外なら開始しない(int guestCount) throws Exception {
		insertTable(1, "A-1");

		startSession(tableToken(1), "{\"guestCount\":" + guestCount + "}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("guestCount"));

		assertNoSessionStarted();
	}

	@Test
	void 人数を指定しなければ開始しない() throws Exception {
		insertTable(1, "A-1");

		startSession(tableToken(1), "{}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("guestCount"));
		startSession(tableToken(1), "{\"guestCount\":null}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("guestCount"));

		assertNoSessionStarted();
	}

	@Test
	void 空席のテーブルでボディが無ければ開始しない() throws Exception {
		insertTable(1, "A-1");

		mockMvc.perform(post(BASE + tableToken(1) + "/session"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		assertNoSessionStarted();
	}

	@ParameterizedTest
	@ValueSource(strings = { "{\"guestCount\":1.5}", "{\"guestCount\":\"abc\"}", "{\"guestCount\":", "abc" })
	void 人数が整数でなければ開始しない(String body) throws Exception {
		insertTable(1, "A-1");

		startSession(tableToken(1), body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		assertNoSessionStarted();
	}

	@Test
	void 未知のフィールドは無視する() throws Exception {
		insertTable(1, "A-1");

		startSession(tableToken(1), "{\"guestCount\":2,\"tableId\":99,\"unknown\":\"x\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("START"))
				.andExpect(jsonPath("$.data.tableName").value("A-1"));
	}

	@Test
	void 会計済みのテーブルでは新しいセッションを開始する() throws Exception {
		// US-09 受け入れ条件 2：次の顧客は人数入力から新しい利用セッションを始める
		insertTable(1, "A-1");
		insertClosedSession(30, 1, "PAID");
		insertClosedSession(31, 1, "FORCE_CLOSED");

		String sessionToken = startAndGetToken(tableToken(1), 4);

		assertThat(sessionToken).isNotEqualTo(sessionToken(30)).isNotEqualTo(sessionToken(31));
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM table_sessions WHERE table_id = 1 AND status = 'OPEN'", Integer.class))
				.isEqualTo(1);
		// 終了済みのセッションはそのまま
		assertThat(sessionStatus(30)).isEqualTo("PAID");
		assertThat(sessionStatus(31)).isEqualTo("FORCE_CLOSED");
	}

	@Test
	void 他のテーブルが利用中でも空席のテーブルで開始できる() throws Exception {
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		insertOpenSession(30, 2, 5, false);

		startSession(tableToken(1), "{\"guestCount\":2}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("START"))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.guestCount").value(2));
	}

	@Test
	void 利用を開始すると店舗側にテーブルが利用中になったことを通知する() throws Exception {
		insertTable(1, "A-1");

		String sessionToken = startAndGetToken(tableToken(1), 3);

		DashboardTableResponse table = capturePublishedTable();
		assertThat(table.tableId()).isEqualTo(1);
		assertThat(table.tableName()).isEqualTo("A-1");
		assertThat(table.displayStatus()).isEqualTo(TableDisplayStatus.IN_USE);
		assertThat(table.sessionId()).isEqualTo(sessionId(sessionToken));
		assertThat(table.guestCount()).isEqualTo(3);
		assertThat(table.startedAt()).hasToString("2026-11-28T12:00+09:00");
		assertThat(table.checkoutRequested()).isFalse();
		assertThat(table.totalAmount()).isZero();
		// 顧客端末への通知は無い
		verify(realtimePublisher, never()).sendToSession(anyString(), any(), any());
	}

	@Test
	void 利用を開始すると店舗側のダッシュボードで利用中になる() throws Exception {
		insertTable(1, "A-1");

		startAndGetToken(tableToken(1), 3);

		MockHttpSession adminSession = login();
		mockMvc.perform(get("/api/admin/dashboard").session(adminSession))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables[0].tableName").value("A-1"))
				.andExpect(jsonPath("$.data.tables[0].displayStatus").value("IN_USE"))
				.andExpect(jsonPath("$.data.tables[0].guestCount").value(3));
	}

	@Test
	void 利用の開始は店舗のログインもCSRFトークンも不要() throws Exception {
		insertTable(1, "A-1");

		// Cookie・CSRF トークン・セッショントークンを付けない
		mockMvc.perform(post(BASE + tableToken(1) + "/session")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"guestCount\":2}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("START"));
	}

	// ---------------------------------------------------------------------
	// 利用への参加（API 詳細仕様 4.2、US-02）
	// ---------------------------------------------------------------------

	@Test
	void 利用中のテーブルでは既存のセッションに参加する() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 4, false);

		startSession(tableToken(1), "{\"guestCount\":2}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("利用に参加しました"))
				.andExpect(jsonPath("$.data.sessionToken").value(sessionToken(30)))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				// 送った人数ではなく、開始時の人数を返す
				.andExpect(jsonPath("$.data.guestCount").value(4))
				.andExpect(jsonPath("$.data.displayStatus").value("IN_USE"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.startedAt").value("2026-11-28T11:00:00+09:00"))
				.andExpect(jsonPath("$.data.result").value("JOIN"));
	}

	@Test
	void 参加しても新しいセッションを作らず人数も変えない() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 4, false);

		startSession(tableToken(1), "{\"guestCount\":2}").andExpect(status().isOk());

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM table_sessions", Integer.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT guest_count FROM table_sessions WHERE id = 30",
				Integer.class)).isEqualTo(4);
	}

	@Test
	void 会計待ちのテーブルでも参加できる() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 4, true);

		startSession(tableToken(1), "{}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.sessionToken").value(sessionToken(30)))
				.andExpect(jsonPath("$.data.displayStatus").value("CHECKOUT_REQUESTED"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(true))
				.andExpect(jsonPath("$.data.result").value("JOIN"));
	}

	@Test
	void 参加では人数を省略できる() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 4, false);

		startSession(tableToken(1), "{}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("JOIN"));
		mockMvc.perform(post(BASE + tableToken(1) + "/session"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("JOIN"))
				.andExpect(jsonPath("$.data.sessionToken").value(sessionToken(30)));
	}

	@ParameterizedTest
	@ValueSource(ints = { 0, 21 })
	void 参加では範囲外の人数を無視する(int guestCount) throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 4, false);

		startSession(tableToken(1), "{\"guestCount\":" + guestCount + "}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("JOIN"))
				.andExpect(jsonPath("$.data.guestCount").value(4));
	}

	@Test
	void 同じテーブルの端末は同じセッショントークンを受け取る() throws Exception {
		insertTable(1, "A-1");

		String first = startAndGetToken(tableToken(1), 2);
		MvcResult joined = startSession(tableToken(1), "{}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("JOIN"))
				.andReturn();

		assertThat((String) JsonPath.read(joined.getResponse().getContentAsString(), "$.data.sessionToken"))
				.isEqualTo(first);
	}

	@Test
	void 参加では店舗側に通知しない() throws Exception {
		insertTable(1, "A-1");
		insertOpenSession(30, 1, 4, false);

		startSession(tableToken(1), "{}").andExpect(status().isOk());

		verify(realtimePublisher, never()).sendToAdmin(any(), any());
		verify(realtimePublisher, never()).sendToSession(anyString(), any(), any());
	}

	// ---------------------------------------------------------------------
	// 無効な QR コード（US-01 受け入れ条件 3）
	// ---------------------------------------------------------------------

	@Test
	void 存在しないテーブルトークンでは開始できない() throws Exception {
		insertTable(1, "A-1");

		startSession("unknowntoken0000000000", "{\"guestCount\":2}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INVALID_TABLE_TOKEN"))
				.andExpect(jsonPath("$.message").value("この QR コードは無効です。店員にお声がけください"))
				.andExpect(jsonPath("$.data").isEmpty());

		assertNoSessionStarted();
	}

	@Test
	void 再発行前の古いテーブルトークンでは開始も参加もできない() throws Exception {
		insertTable(1, "A-1");
		insertTable(2, "A-2");
		String oldToken = tableToken(1);
		jdbcTemplate.update("UPDATE dining_tables SET table_token = 'regeneratedtoken000001' WHERE id = 1");
		insertOpenSession(30, 2, 2, false);
		String oldTokenOfInUseTable = tableToken(2);
		jdbcTemplate.update("UPDATE dining_tables SET table_token = 'regeneratedtoken000002' WHERE id = 2");

		startSession(oldToken, "{\"guestCount\":2}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INVALID_TABLE_TOKEN"));
		// 利用中のテーブルの古いトークンで既存のセッションのトークンを受け取れない
		startSession(oldTokenOfInUseTable, "{}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INVALID_TABLE_TOKEN"));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM table_sessions", Integer.class)).isEqualTo(1);
	}

	@Test
	void 削除したテーブルでは開始できない() throws Exception {
		insertTable(1, "A-1");
		jdbcTemplate.update("UPDATE dining_tables SET deleted = TRUE WHERE id = 1");

		startSession(tableToken(1), "{\"guestCount\":2}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INVALID_TABLE_TOKEN"));

		assertNoSessionStarted();
	}

	@Test
	void 無効なテーブルトークンは人数の誤りより先に判定する() throws Exception {
		startSession("unknowntoken0000000000", "{\"guestCount\":0}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INVALID_TABLE_TOKEN"));
	}

	// ---------------------------------------------------------------------
	// 同時実行（技術設計書 5.5、12）
	// ---------------------------------------------------------------------

	@Test
	void 同じテーブルで同時に開始してもOPENのセッションは1つだけで全員が同じセッションを受け取る() throws Exception {
		insertTable(1, "A-1");

		int threads = 8;
		List<Callable<StartSessionResponse>> tasks = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			int guestCount = i + 1;
			tasks.add(() -> customerSessionService.startOrJoin(tableToken(1), guestCount));
		}
		List<Object> results = runConcurrently(tasks);

		assertThat(results).allMatch(r -> r instanceof StartSessionResponse);
		List<StartSessionResponse> responses = results.stream().map(r -> (StartSessionResponse) r).toList();
		assertThat(responses).filteredOn(r -> r.result() == SessionStartResult.START).hasSize(1);
		assertThat(responses).filteredOn(r -> r.result() == SessionStartResult.JOIN).hasSize(threads - 1);
		StartSessionResponse started = responses.stream().filter(r -> r.result() == SessionStartResult.START)
				.findFirst().orElseThrow();
		// 参加した端末は、開始した端末と同じトークンと人数を受け取る
		assertThat(responses).extracting(StartSessionResponse::sessionToken).containsOnly(started.sessionToken());
		assertThat(responses).extracting(StartSessionResponse::guestCount).containsOnly(started.guestCount());

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM table_sessions WHERE table_id = 1",
				Integer.class)).isEqualTo(1);
		verify(realtimePublisher).sendToAdmin(eq(RealtimeMessageType.TABLE_STATUS_CHANGED), any());
	}

	// ---------------------------------------------------------------------
	// テストデータ
	// ---------------------------------------------------------------------

	private void insertTable(long id, String name) {
		jdbcTemplate.update("INSERT INTO dining_tables (id, name, table_token, deleted) VALUES (?, ?, ?, FALSE)",
				id, name, tableToken(id));
	}

	/** テーブルトークンは 22 文字 */
	private static String tableToken(long id) {
		return String.format("token%017d", id);
	}

	/** 2026-11-28 11:00 に始まった利用中のセッション */
	private void insertOpenSession(long id, long tableId, int guestCount, boolean checkoutRequested) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, ?, 'OPEN', ?, '2026-11-28 11:00:00', NULL)
				""", id, sessionToken(id), tableId, guestCount, checkoutRequested);
	}

	/** 2026-11-28 10:00 に始まり 11:00 に終了した人数 2 のセッション */
	private void insertClosedSession(long id, long tableId, String status) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, 2, ?, FALSE, '2026-11-28 10:00:00', '2026-11-28 11:00:00')
				""", id, sessionToken(id), tableId, status);
	}

	private static String sessionToken(long id) {
		return String.format("session%015d", id);
	}

	private String sessionStatus(long sessionId) {
		return jdbcTemplate.queryForObject("SELECT status FROM table_sessions WHERE id = ?", String.class,
				sessionId);
	}

	private long sessionId(String sessionToken) {
		return jdbcTemplate.queryForObject("SELECT id FROM table_sessions WHERE session_token = ?", Long.class,
				sessionToken);
	}

	private void assertNoSessionStarted() {
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM table_sessions", Integer.class)).isZero();
		verify(realtimePublisher, never()).sendToAdmin(any(), any());
	}

	/** 店舗側に送った TABLE_STATUS_CHANGED のテーブル（1 回だけ送ること） */
	private DashboardTableResponse capturePublishedTable() {
		ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
		verify(realtimePublisher).sendToAdmin(eq(RealtimeMessageType.TABLE_STATUS_CHANGED), data.capture());
		assertThat(data.getValue()).isInstanceOf(DashboardTableResponse.class);
		return (DashboardTableResponse) data.getValue();
	}

	/** タスクを同時に開始し、結果を順に返す。成功は戻り値、業務エラーは ErrorCode */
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

	private ResultActions getTable(String tableToken) throws Exception {
		return mockMvc.perform(get(BASE + tableToken));
	}

	private ResultActions startSession(String tableToken, String body) throws Exception {
		return mockMvc.perform(post(BASE + tableToken + "/session")
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private String startAndGetToken(String tableToken, int guestCount) throws Exception {
		MvcResult result = startSession(tableToken, "{\"guestCount\":" + guestCount + "}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("START"))
				.andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(), "$.data.sessionToken");
	}

	// 画面と同じ手順で店舗側にログインする（CSRF の Cookie を受け取り、ヘッダーに付けて送る）
	private MockHttpSession login() throws Exception {
		Cookie csrfCookie = mockMvc.perform(get("/api/admin/auth/me")).andReturn().getResponse()
				.getCookie(CSRF_COOKIE);
		MvcResult result = mockMvc.perform(post("/api/admin/auth/login")
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + INITIAL_PASSWORD + "\"}"))
				.andExpect(status().isOk())
				.andReturn();
		return (MockHttpSession) result.getRequest().getSession(false);
	}
}
