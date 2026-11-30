package com.mikazuki.tableorder.session;

import static org.assertj.core.api.Assertions.assertThat;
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
 * 利用終了・エラー画面（SC-C-07）が、利用を続けられるかを確かめるために呼ぶ API
 * （F-C-09、US-09、API 詳細仕様 1.1、4.3）。
 * 会計済み・強制クローズ済みなら SESSION_CLOSED（410）、再開されたら再び取得できる。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, CustomerCurrentSessionControllerTest.ClockTestConfig.class })
class CustomerCurrentSessionControllerTest {

	private static final String SESSION = "/api/customer/session";
	private static final String SESSION_TOKEN_HEADER = "X-Session-Token";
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

		insertTable(1, "A-1");
	}

	// ---------------------------------------------------------------------
	// 利用中のセッション（API 詳細仕様 2.1、4.3）
	// ---------------------------------------------------------------------

	@Test
	void 利用中のセッションは顧客向けセッションを返す() throws Exception {
		insertOpenSession(30, 1, 3, false);

		getSession(sessionToken(30))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("OK"))
				.andExpect(jsonPath("$.data.sessionToken").value(sessionToken(30)))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.guestCount").value(3))
				.andExpect(jsonPath("$.data.displayStatus").value("IN_USE"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.startedAt").value("2026-11-28T11:00:00+09:00"));
	}

	@Test
	void 会計待ちのセッションは会計待ちを返す() throws Exception {
		insertOpenSession(30, 1, 2, true);

		getSession(sessionToken(30))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.displayStatus").value("CHECKOUT_REQUESTED"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(true));
	}

	@Test
	void 利用開始APIだけに付くresultと店舗向けの項目は返さない() throws Exception {
		insertOpenSession(30, 1, 2, false);

		getSession(sessionToken(30))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").doesNotExist())
				.andExpect(jsonPath("$.data.sessionId").doesNotExist())
				.andExpect(jsonPath("$.data.id").doesNotExist())
				.andExpect(jsonPath("$.data.tableId").doesNotExist())
				.andExpect(jsonPath("$.data.tableToken").doesNotExist())
				.andExpect(jsonPath("$.data.status").doesNotExist())
				.andExpect(jsonPath("$.data.closedAt").doesNotExist());
	}

	@Test
	void 同じテーブルの別の利用セッションではなくトークンのセッションを返す() throws Exception {
		insertTable(2, "B-1");
		insertClosedSession(29, 1, "PAID");
		insertOpenSession(30, 1, 4, false);
		insertOpenSession(40, 2, 1, false);

		getSession(sessionToken(40))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.sessionToken").value(sessionToken(40)))
				.andExpect(jsonPath("$.data.tableName").value("B-1"))
				.andExpect(jsonPath("$.data.guestCount").value(1));
	}

	@Test
	void 店舗のログインが無くても取得できる() throws Exception {
		insertOpenSession(30, 1, 2, false);

		getSession(sessionToken(30)).andExpect(status().isOk());
	}

	// ---------------------------------------------------------------------
	// 利用終了（US-09 受け入れ条件 1、API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = { "PAID", "FORCE_CLOSED" })
	void 終了した利用セッションなら410でSESSION_CLOSED(String sessionStatus) throws Exception {
		insertClosedSession(30, 1, sessionStatus);

		getSession(sessionToken(30))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("SESSION_CLOSED"))
				.andExpect(jsonPath("$.message").value("ご利用は終了しました"))
				.andExpect(jsonPath("$.data").value(nullValue()));
	}

	@Test
	void 店舗側で会計済みにすると同じトークンでは410になる() throws Exception {
		String token = startSession(2);
		getSession(token).andExpect(status().isOk());

		AdminLogin admin = login();
		postAsAdmin(admin, "/api/admin/sessions/" + sessionIdOf(token) + "/checkout").andExpect(status().isOk());

		getSession(token)
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("SESSION_CLOSED"));
	}

	@Test
	void 店舗側で強制クローズすると同じトークンでは410になる() throws Exception {
		String token = startSession(2);

		AdminLogin admin = login();
		postAsAdmin(admin, "/api/admin/sessions/" + sessionIdOf(token) + "/force-close").andExpect(status().isOk());

		getSession(token)
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("SESSION_CLOSED"));
	}

	@Test
	void 会計後に次の客が利用を開始しても前の客のトークンは410のままで新しいトークンは取得できる() throws Exception {
		// US-09 受け入れ条件 2
		String previous = startSession(2);
		AdminLogin admin = login();
		postAsAdmin(admin, "/api/admin/sessions/" + sessionIdOf(previous) + "/checkout").andExpect(status().isOk());

		String next = startSession(4);

		assertThat(next).isNotEqualTo(previous);
		getSession(previous)
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("SESSION_CLOSED"));
		getSession(next)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.sessionToken").value(next))
				.andExpect(jsonPath("$.data.guestCount").value(4));
	}

	// ---------------------------------------------------------------------
	// 再開（US-09 受け入れ条件 3、US-18）
	// ---------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = { "checkout", "force-close" })
	void 店舗側で直前の利用を再開すると同じトークンで再び取得できる(String closeAction) throws Exception {
		String token = startSession(3);
		AdminLogin admin = login();
		postAsAdmin(admin, "/api/admin/sessions/" + sessionIdOf(token) + "/" + closeAction)
				.andExpect(status().isOk());
		getSession(token).andExpect(status().isGone());

		postAsAdmin(admin, "/api/admin/tables/1/reopen-last-session").andExpect(status().isOk());

		getSession(token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.sessionToken").value(token))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.guestCount").value(3))
				.andExpect(jsonPath("$.data.displayStatus").value("IN_USE"))
				.andExpect(jsonPath("$.data.checkoutRequested").value(false))
				.andExpect(jsonPath("$.data.startedAt").value("2026-11-28T12:00:00+09:00"));
	}

	// ---------------------------------------------------------------------
	// セッショントークン（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@Test
	void セッショントークンが無ければ401() throws Exception {
		insertOpenSession(30, 1, 2, false);

		mockMvc.perform(get(SESSION))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.data").value(nullValue()));
	}

	@ParameterizedTest
	@ValueSource(strings = { "unknown-session-token0", " ", "SESSION000000000000030" })
	void 存在しないセッショントークンなら401(String token) throws Exception {
		insertOpenSession(30, 1, 2, false);

		getSession(token)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.data").value(nullValue()));
	}

	@Test
	void テーブルトークンをセッショントークンとして送っても401() throws Exception {
		insertOpenSession(30, 1, 2, false);

		getSession(tableToken(1))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	// ---------------------------------------------------------------------
	// テストデータ
	// ---------------------------------------------------------------------

	private ResultActions getSession(String token) throws Exception {
		return mockMvc.perform(get(SESSION).header(SESSION_TOKEN_HEADER, token));
	}

	/** 画面と同じく利用開始 API でテーブル 1 の利用を開始し、セッショントークンを返す */
	private String startSession(int guestCount) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/customer/tables/" + tableToken(1) + "/session")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"guestCount\":" + guestCount + "}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("START"))
				.andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(), "$.data.sessionToken");
	}

	private long sessionIdOf(String sessionToken) {
		return jdbcTemplate.queryForObject("SELECT id FROM table_sessions WHERE session_token = ?", Long.class,
				sessionToken);
	}

	private void insertTable(long id, String name) {
		jdbcTemplate.update("INSERT INTO dining_tables (id, name, table_token, deleted) VALUES (?, ?, ?, FALSE)",
				id, name, tableToken(id));
	}

	/** テーブルトークンは 22 文字 */
	private static String tableToken(long id) {
		return String.format("token%017d", id);
	}

	/** セッショントークンは 22 文字 */
	private static String sessionToken(long id) {
		return String.format("session%015d", id);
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

	/** 店舗のログインセッションと、ログイン後の CSRF の Cookie */
	private record AdminLogin(MockHttpSession session, Cookie csrfCookie) {
	}

	private ResultActions postAsAdmin(AdminLogin admin, String path) throws Exception {
		return mockMvc.perform(post(path)
				.session(admin.session())
				.cookie(admin.csrfCookie())
				.header(CSRF_HEADER, admin.csrfCookie().getValue()));
	}

	// 画面と同じ手順でログインする（CSRF の Cookie を受け取り、ヘッダーに付けて送る）
	private AdminLogin login() throws Exception {
		Cookie initialCsrfCookie = mockMvc.perform(get("/api/admin/auth/me")).andReturn().getResponse()
				.getCookie(CSRF_COOKIE);
		MvcResult result = mockMvc.perform(post("/api/admin/auth/login")
				.cookie(initialCsrfCookie)
				.header(CSRF_HEADER, initialCsrfCookie.getValue())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + INITIAL_PASSWORD + "\"}"))
				.andExpect(status().isOk())
				.andReturn();
		// ログインで CSRF トークンが作り直されるため、ログインのレスポンスで受け取った値を使う
		return new AdminLogin((MockHttpSession) result.getRequest().getSession(false),
				result.getResponse().getCookie(CSRF_COOKIE));
	}
}
