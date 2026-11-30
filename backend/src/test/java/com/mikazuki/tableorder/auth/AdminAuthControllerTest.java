package com.mikazuki.tableorder.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.mikazuki.tableorder.MutableClock;
import com.mikazuki.tableorder.TestcontainersConfiguration;
import com.mikazuki.tableorder.config.ClockConfig;

import jakarta.servlet.http.Cookie;

/**
 * 管理者のログイン・ログアウト・ログイン状態確認・パスワード変更（US-10、US-11、API 詳細仕様 5.1〜5.4）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, AdminAuthControllerTest.ClockTestConfig.class })
class AdminAuthControllerTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";
	private static final String WRONG_PASSWORD = "wrong-password";
	private static final String NEW_PASSWORD = "new-password-2026";
	private static final String PASSWORD_URL = "/api/admin/auth/password";
	private static final String CSRF_COOKIE = "XSRF-TOKEN";
	private static final String CSRF_HEADER = "X-XSRF-TOKEN";
	private static final Instant START = Instant.parse("2026-11-28T10:00:00Z");
	private static final DateTimeFormatter LOCKED_UNTIL_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

	@TestConfiguration(proxyBeanMethods = false)
	static class ClockTestConfig {

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock(START, ClockConfig.ZONE_ID);
		}
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private MutableClock clock;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	/** テスト前のパスワードのハッシュ値。パスワード変更のテスト後に戻し、他のテストが初期パスワードでログインできるようにする */
	private String originalPasswordHash;

	@BeforeEach
	void setUp() {
		clock.setInstant(START);
		jdbcTemplate.update(
				"UPDATE admin_account SET failed_login_count = 0, locked_until = NULL, lock_count = 0 WHERE id = 1");
		originalPasswordHash = selectPasswordHash();
	}

	@AfterEach
	void restorePasswordHash() {
		jdbcTemplate.update("UPDATE admin_account SET password_hash = ? WHERE id = 1", originalPasswordHash);
	}

	@Test
	void 正しいパスワードでログインできる() throws Exception {
		login(INITIAL_PASSWORD)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("ログインしました"))
				.andExpect(jsonPath("$.data.loggedIn").value(true))
				.andExpect(cookie().exists(CSRF_COOKIE));
	}

	@Test
	void ログイン後はログイン状態を確認できる() throws Exception {
		MockHttpSession session = loginAndGetSession();

		mockMvc.perform(get("/api/admin/auth/me").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.loggedIn").value(true));
	}

	@Test
	void 未ログインでログイン状態を確認すると認証エラーになりCSRFのCookieを受け取れる() throws Exception {
		mockMvc.perform(get("/api/admin/auth/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(cookie().exists(CSRF_COOKIE));
	}

	@Test
	void 誤ったパスワードではログインできない() throws Exception {
		login(WRONG_PASSWORD)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_PASSWORD"))
				.andExpect(jsonPath("$.message").value("パスワードが正しくありません"))
				.andExpect(jsonPath("$.data").value(nullValue()));
	}

	@Test
	void 五回連続で失敗すると十五分間ログインできない() throws Exception {
		for (int i = 0; i < 4; i++) {
			login(WRONG_PASSWORD).andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
		}

		login(WRONG_PASSWORD)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("LOGIN_LOCKED"))
				.andExpect(jsonPath("$.data.lockedUntil").value("2026-11-28T19:15:00+09:00"));

		// ロック中は正しいパスワードでもログインできない
		clock.advance(Duration.ofMinutes(14).plusSeconds(59));
		login(INITIAL_PASSWORD)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));

		// 15 分たつとログインできる
		clock.advance(Duration.ofSeconds(1));
		login(INITIAL_PASSWORD).andExpect(status().isOk());
	}

	@Test
	void ロック解除後は失敗回数を数え直す() throws Exception {
		for (int i = 0; i < 5; i++) {
			login(WRONG_PASSWORD);
		}
		clock.advance(Duration.ofMinutes(15));

		login(WRONG_PASSWORD)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
	}

	@Test
	void ログインに成功すると失敗回数が戻る() throws Exception {
		for (int i = 0; i < 4; i++) {
			login(WRONG_PASSWORD);
		}
		login(INITIAL_PASSWORD).andExpect(status().isOk());

		for (int i = 0; i < 4; i++) {
			login(WRONG_PASSWORD).andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
		}
	}

	@Test
	void ロック解除後に再び五回失敗するとロック時間が前回の二倍になる() throws Exception {
		// 1 回目：15 分
		assertLockDuration(Duration.ofMinutes(15));
		clock.advance(Duration.ofMinutes(15));

		// 2 回目：30 分
		assertLockDuration(Duration.ofMinutes(30));
		clock.advance(Duration.ofMinutes(30));

		// 3 回目：1 時間
		assertLockDuration(Duration.ofHours(1));
	}

	@Test
	void ロック時間は最長二十四時間になる() throws Exception {
		// 15 分 × 2^(n − 1)：7 回目は 16 時間、8 回目以降は 24 時間で頭打ち
		for (int n = 1; n <= 9; n++) {
			Duration expected = Duration.ofMinutes(15L << (n - 1));
			if (expected.compareTo(Duration.ofHours(24)) > 0) {
				expected = Duration.ofHours(24);
			}
			assertLockDuration(expected);
			clock.advance(expected);
		}
	}

	@Test
	void ログインに成功すると次のロック時間は十五分に戻る() throws Exception {
		assertLockDuration(Duration.ofMinutes(15));
		clock.advance(Duration.ofMinutes(15));
		assertLockDuration(Duration.ofMinutes(30));
		clock.advance(Duration.ofMinutes(30));

		login(INITIAL_PASSWORD).andExpect(status().isOk());

		assertLockDuration(Duration.ofMinutes(15));
	}

	@Test
	void 未ログインで店舗側のAPIにアクセスすると認証エラーになる() throws Exception {
		// /auth/me 以外の /api/admin/** も保護されていることを確認する（ダッシュボード取得、API 詳細仕様 5.5）
		mockMvc.perform(get("/api/admin/dashboard"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.data").value(nullValue()));
	}

	@Test
	void パスワードが空なら入力エラーになる() throws Exception {
		login("")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("password"));
	}

	@Test
	void 七十二バイトを超えるパスワードは入力エラーになり失敗回数に数えない() throws Exception {
		login("a".repeat(73))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("password"));

		Integer failedLoginCount = jdbcTemplate.queryForObject(
				"SELECT failed_login_count FROM admin_account WHERE id = 1", Integer.class);
		assertThat(failedLoginCount).isZero();
	}

	@Test
	void CSRFトークンが無いとログインできない() throws Exception {
		mockMvc.perform(post("/api/admin/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + INITIAL_PASSWORD + "\"}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void ログアウトすると店舗側のAPIにアクセスできなくなる() throws Exception {
		MvcResult loginResult = login(INITIAL_PASSWORD).andExpect(status().isOk()).andReturn();
		MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
		// ログインで CSRF トークンが作り直されるため、ログインのレスポンスで受け取った値を使う
		Cookie csrfCookie = loginResult.getResponse().getCookie(CSRF_COOKIE);

		mockMvc.perform(withCsrf(post("/api/admin/auth/logout"), csrfCookie).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("ログアウトしました"))
				.andExpect(jsonPath("$.data").value(nullValue()));

		mockMvc.perform(get("/api/admin/auth/me").session(session))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void ログインから十二時間たつと再ログインが必要になる() throws Exception {
		MockHttpSession session = loginAndGetSession();

		clock.advance(Duration.ofHours(12).minusSeconds(1));
		mockMvc.perform(get("/api/admin/auth/me").session(session)).andExpect(status().isOk());

		clock.advance(Duration.ofSeconds(1));
		mockMvc.perform(get("/api/admin/auth/me").session(session))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void ログインするとセッションIDが変わる() throws Exception {
		MockHttpSession before = new MockHttpSession();
		String beforeId = before.getId();

		MockHttpSession after = (MockHttpSession) mockMvc.perform(withCsrf(post("/api/admin/auth/login"), fetchCsrfCookie())
				.session(before)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + INITIAL_PASSWORD + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data", notNullValue()))
				.andReturn().getRequest().getSession(false);

		assertThat(after).isNotNull();
		assertThat(after.getId()).isNotEqualTo(beforeId);
		assertThat(before.isInvalid()).isTrue();
	}

	// ---- パスワード変更（US-11、API 詳細仕様 5.4） ----

	@Test
	void パスワードを変更すると新しいパスワードでログインでき古いパスワードではログインできない() throws Exception {
		changePassword(loginAndGetCsrf(), INITIAL_PASSWORD, NEW_PASSWORD)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("パスワードを変更しました"))
				.andExpect(jsonPath("$.data").value(nullValue()));

		login(NEW_PASSWORD).andExpect(status().isOk());
		login(INITIAL_PASSWORD)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
	}

	@Test
	void 変更後のパスワードはBCryptのハッシュ値で保存される() throws Exception {
		changePassword(loginAndGetCsrf(), INITIAL_PASSWORD, NEW_PASSWORD).andExpect(status().isOk());

		String passwordHash = selectPasswordHash();
		assertThat(passwordHash).doesNotContain(NEW_PASSWORD).isNotEqualTo(originalPasswordHash);
		assertThat(new BCryptPasswordEncoder().matches(NEW_PASSWORD, passwordHash)).isTrue();
	}

	@Test
	void パスワードを変更してもログイン状態は続く() throws Exception {
		LoggedIn loggedIn = loginAndGetCsrf();
		changePassword(loggedIn, INITIAL_PASSWORD, NEW_PASSWORD).andExpect(status().isOk());

		mockMvc.perform(get("/api/admin/auth/me").session(loggedIn.session()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.loggedIn").value(true));
	}

	@Test
	void 現在のパスワードを誤ると変更されない() throws Exception {
		changePassword(loginAndGetCsrf(), WRONG_PASSWORD, NEW_PASSWORD)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_PASSWORD"))
				.andExpect(jsonPath("$.message").value("パスワードが正しくありません"))
				.andExpect(jsonPath("$.data").value(nullValue()));

		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);
		login(INITIAL_PASSWORD).andExpect(status().isOk());
		login(NEW_PASSWORD).andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
	}

	@Test
	void 現在のパスワードの誤りはログインの失敗として数えられ五回でロックされる() throws Exception {
		LoggedIn loggedIn = loginAndGetCsrf();
		for (int i = 0; i < 4; i++) {
			changePassword(loggedIn, WRONG_PASSWORD, NEW_PASSWORD)
					.andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
		}

		changePassword(loggedIn, WRONG_PASSWORD, NEW_PASSWORD)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("LOGIN_LOCKED"))
				.andExpect(jsonPath("$.data.lockedUntil").value("2026-11-28T19:15:00+09:00"));

		// ロック中は正しい現在のパスワードでも変更できず、ログインもできない
		changePassword(loggedIn, INITIAL_PASSWORD, NEW_PASSWORD)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));
		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);
		login(INITIAL_PASSWORD).andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));

		// ロック中でもログイン状態は続く
		mockMvc.perform(get("/api/admin/auth/me").session(loggedIn.session())).andExpect(status().isOk());

		// ロックが解除されると変更できる
		clock.advance(Duration.ofMinutes(15));
		changePassword(loggedIn, INITIAL_PASSWORD, NEW_PASSWORD).andExpect(status().isOk());
	}

	@Test
	void ログインと現在のパスワードの誤りは合わせて数えられる() throws Exception {
		LoggedIn loggedIn = loginAndGetCsrf();
		for (int i = 0; i < 2; i++) {
			login(WRONG_PASSWORD).andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
		}
		for (int i = 0; i < 2; i++) {
			changePassword(loggedIn, WRONG_PASSWORD, NEW_PASSWORD)
					.andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
		}

		login(WRONG_PASSWORD).andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));
	}

	@Test
	void 八文字未満の新しいパスワードは変更されず条件が表示される() throws Exception {
		changePassword(loginAndGetCsrf(), INITIAL_PASSWORD, "b234567")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("newPassword"))
				.andExpect(jsonPath("$.data.fields[0].message").value("8 文字以上で入力してください"));

		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);
	}

	@Test
	void 八文字ちょうどの新しいパスワードに変更できる() throws Exception {
		changePassword(loginAndGetCsrf(), INITIAL_PASSWORD, "b2345678").andExpect(status().isOk());

		login("b2345678").andExpect(status().isOk());
	}

	@Test
	void 新しいパスワードの文字数はコードポイントで数える() throws Exception {
		LoggedIn loggedIn = loginAndGetCsrf();
		// 絵文字 1 文字は UTF-16 で 2 単位。4 文字（UTF-16 で 8 単位）は 8 文字未満として扱う
		changePassword(loggedIn, INITIAL_PASSWORD, "😀".repeat(4))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.data.fields[0].field").value("newPassword"));
		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);

		// 8 文字（UTF-8 で 32 バイト）なら変更できる
		changePassword(loggedIn, INITIAL_PASSWORD, "😀".repeat(8)).andExpect(status().isOk());
		login("😀".repeat(8)).andExpect(status().isOk());
	}

	@Test
	void 新しいパスワードが短すぎるときは現在のパスワードを誤っても失敗回数に数えない() throws Exception {
		changePassword(loginAndGetCsrf(), WRONG_PASSWORD, "short")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		assertThat(selectFailedLoginCount()).isZero();
	}

	@Test
	void 七十二バイトちょうどの新しいパスワードに変更できる() throws Exception {
		// 「あ」は UTF-8 で 3 バイト。24 文字で 72 バイト
		String password = "あ".repeat(24);
		changePassword(loginAndGetCsrf(), INITIAL_PASSWORD, password).andExpect(status().isOk());

		login(password).andExpect(status().isOk());
	}

	@Test
	void 七十二バイトを超える新しいパスワードは入力エラーになる() throws Exception {
		changePassword(loginAndGetCsrf(), INITIAL_PASSWORD, "あ".repeat(24) + "a")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("newPassword"));

		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);
	}

	@Test
	void 七十二バイトを超える現在のパスワードは入力エラーになり失敗回数に数えない() throws Exception {
		changePassword(loginAndGetCsrf(), "a".repeat(73), NEW_PASSWORD)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("currentPassword"));

		assertThat(selectFailedLoginCount()).isZero();
		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);
	}

	@Test
	void 現在のパスワードが空なら入力エラーになる() throws Exception {
		changePassword(loginAndGetCsrf(), "", NEW_PASSWORD)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("currentPassword"));

		assertThat(selectFailedLoginCount()).isZero();
	}

	@Test
	void 新しいパスワードが空なら入力エラーになる() throws Exception {
		changePassword(loginAndGetCsrf(), INITIAL_PASSWORD, "")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("newPassword"));

		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);
	}

	@Test
	void 項目が無ければ入力エラーになる() throws Exception {
		LoggedIn loggedIn = loginAndGetCsrf();
		mockMvc.perform(withCsrf(put(PASSWORD_URL), loggedIn.csrfCookie())
				.session(loggedIn.session())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields.length()").value(2));

		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);
	}

	@Test
	void 未ログインではパスワードを変更できない() throws Exception {
		mockMvc.perform(withCsrf(put(PASSWORD_URL), fetchCsrfCookie())
				.contentType(MediaType.APPLICATION_JSON)
				.content(passwordJson(INITIAL_PASSWORD, NEW_PASSWORD)))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);
	}

	@Test
	void CSRFトークンが無いとパスワードを変更できない() throws Exception {
		LoggedIn loggedIn = loginAndGetCsrf();
		mockMvc.perform(put(PASSWORD_URL)
				.session(loggedIn.session())
				.contentType(MediaType.APPLICATION_JSON)
				.content(passwordJson(INITIAL_PASSWORD, NEW_PASSWORD)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(selectPasswordHash()).isEqualTo(originalPasswordHash);
	}

	@Test
	void パスワード変更の入力はtoStringで平文を出さない() {
		String text = new ChangePasswordRequest(INITIAL_PASSWORD, NEW_PASSWORD).toString();

		assertThat(text).doesNotContain(INITIAL_PASSWORD).doesNotContain(NEW_PASSWORD);
	}

	// 現在時刻から 5 回連続で失敗させ、5 回目でロックされ、ロック期限が現在時刻 + expected であることを確認する
	private void assertLockDuration(Duration expected) throws Exception {
		for (int i = 0; i < 4; i++) {
			login(WRONG_PASSWORD).andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
		}
		String expectedLockedUntil = LOCKED_UNTIL_FORMAT.format(
				clock.instant().plus(expected).atZone(ClockConfig.ZONE_ID));

		login(WRONG_PASSWORD)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("LOGIN_LOCKED"))
				.andExpect(jsonPath("$.data.lockedUntil").value(expectedLockedUntil));
	}

	// 画面と同じ手順で CSRF トークンを受け取る（GET /api/admin/auth/me の Cookie）
	private Cookie fetchCsrfCookie() throws Exception {
		Cookie cookie = mockMvc.perform(get("/api/admin/auth/me")).andReturn().getResponse().getCookie(CSRF_COOKIE);
		assertThat(cookie).isNotNull();
		return cookie;
	}

	// axios と同じく、Cookie の値を X-XSRF-TOKEN ヘッダーに付ける
	private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder builder, Cookie csrfCookie) {
		return builder.cookie(csrfCookie).header(CSRF_HEADER, csrfCookie.getValue());
	}

	private ResultActions login(String password) throws Exception {
		return mockMvc.perform(withCsrf(post("/api/admin/auth/login"), fetchCsrfCookie())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + password + "\"}"));
	}

	private MockHttpSession loginAndGetSession() throws Exception {
		return (MockHttpSession) login(INITIAL_PASSWORD)
				.andExpect(status().isOk())
				.andReturn().getRequest().getSession(false);
	}

	private record LoggedIn(MockHttpSession session, Cookie csrfCookie) {
	}

	// ログインし、セッションと、ログインのレスポンスで作り直された CSRF トークンを受け取る
	private LoggedIn loginAndGetCsrf() throws Exception {
		MvcResult result = login(INITIAL_PASSWORD).andExpect(status().isOk()).andReturn();
		MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
		Cookie csrfCookie = result.getResponse().getCookie(CSRF_COOKIE);
		assertThat(csrfCookie).isNotNull();
		return new LoggedIn(session, csrfCookie);
	}

	private ResultActions changePassword(LoggedIn loggedIn, String currentPassword, String newPassword)
			throws Exception {
		return mockMvc.perform(withCsrf(put(PASSWORD_URL), loggedIn.csrfCookie())
				.session(loggedIn.session())
				.contentType(MediaType.APPLICATION_JSON)
				.content(passwordJson(currentPassword, newPassword)));
	}

	private static String passwordJson(String currentPassword, String newPassword) {
		return "{\"currentPassword\":\"" + currentPassword + "\",\"newPassword\":\"" + newPassword + "\"}";
	}

	private String selectPasswordHash() {
		return jdbcTemplate.queryForObject("SELECT password_hash FROM admin_account WHERE id = 1", String.class);
	}

	private int selectFailedLoginCount() {
		return jdbcTemplate.queryForObject("SELECT failed_login_count FROM admin_account WHERE id = 1", Integer.class);
	}
}
