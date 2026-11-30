package com.mikazuki.tableorder.call;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.mikazuki.tableorder.MutableClock;
import com.mikazuki.tableorder.TestcontainersConfiguration;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.dashboard.DashboardTableResponse;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * 呼び出し（SC-C-06）から呼ぶ店員呼び出し API（F-C-08、US-08、API 詳細仕様 4.11）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, CustomerStaffCallControllerTest.ClockTestConfig.class })
class CustomerStaffCallControllerTest {

	private static final String CALLS = "/api/customer/calls";
	private static final String SESSION_TOKEN_HEADER = "X-Session-Token";
	/** テーブル 1（A-1）の利用中のセッション */
	private static final long SESSION_ID = 1;
	/** 2026-11-28 12:00:00（Asia/Tokyo） */
	private static final Instant NOON = Instant.parse("2026-11-28T03:00:00Z");
	private static final String NOON_TEXT = "2026-11-28T12:00:00+09:00";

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

		insertTable(1, "A-1");
		insertSession(SESSION_ID, 1, "OPEN");
		clearInvocations(realtimePublisher);
	}

	// ---------------------------------------------------------------------
	// 呼び出しの作成（US-08 受け入れ条件 1・2）
	// ---------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = { "STAFF", "WATER", "CHECKOUT" })
	void 呼び出すと201で店員が伺いますと呼び出しを返す(String callType) throws Exception {
		call(SESSION_ID, callType)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("店員が伺います"))
				.andExpect(jsonPath("$.data.callId").value(notNullValue()))
				.andExpect(jsonPath("$.data.callType").value(callType))
				.andExpect(jsonPath("$.data.calledAt").value(NOON_TEXT));
	}

	@ParameterizedTest
	@ValueSource(strings = { "STAFF", "WATER", "CHECKOUT" })
	void 呼び出しを利用セッションに1件登録し_返したcallIdと一致する(String callType) throws Exception {
		String body = call(SESSION_ID, callType)
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		long callId = com.jayway.jsonpath.JsonPath.<Number>read(body, "$.data.callId").longValue();

		assertThat(countCalls()).isEqualTo(1);
		var row = jdbcTemplate.queryForMap("SELECT * FROM staff_calls WHERE id = ?", callId);
		assertThat(((Number) row.get("session_id")).longValue()).isEqualTo(SESSION_ID);
		assertThat(row.get("call_type")).isEqualTo(callType);
		assertThat(row.get("called_at").toString()).isEqualTo("2026-11-28T12:00");
	}

	@Test
	void 顧客向けの呼び出しにはテーブル_セッションの項目とトークンを含めない() throws Exception {
		call(SESSION_ID, "STAFF")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data", not(hasKey("tableId"))))
				.andExpect(jsonPath("$.data", not(hasKey("tableName"))))
				.andExpect(jsonPath("$.data", not(hasKey("sessionId"))))
				.andExpect(jsonPath("$.data", not(hasKey("sessionToken"))));
	}

	@Test
	void 店舗のログインとCSRFが無くても呼び出せる() throws Exception {
		call(SESSION_ID, "WATER").andExpect(status().isCreated());
	}

	@Test
	void 未知のJSONフィールドは無視する() throws Exception {
		mockMvc.perform(post(CALLS).header(SESSION_TOKEN_HEADER, sessionToken(SESSION_ID))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"callType\":\"STAFF\",\"tableId\":99,\"note\":\"x\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.callType").value("STAFF"));
		assertThat(countCalls()).isEqualTo(1);
	}

	// ---------------------------------------------------------------------
	// 店舗側への通知（US-08 受け入れ条件 2、技術設計書 10.3）
	// ---------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = { "STAFF", "WATER", "CHECKOUT" })
	void 呼び出すと店舗側にテーブル名と種別付きでCALL_CREATEDを送る(String callType) throws Exception {
		String body = call(SESSION_ID, callType).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		long callId = com.jayway.jsonpath.JsonPath.<Number>read(body, "$.data.callId").longValue();

		ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
		verify(realtimePublisher, times(1)).sendToAdmin(eq(RealtimeMessageType.CALL_CREATED), data.capture());
		assertThat(data.getValue()).isEqualTo(new AdminStaffCallResponse(callId, 1, "A-1", SESSION_ID,
				StaffCallType.valueOf(callType), OffsetDateTime.parse(NOON_TEXT)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "STAFF", "WATER", "CHECKOUT" })
	void 呼び出しは顧客のセッショントピックには送らない(String callType) throws Exception {
		call(SESSION_ID, callType).andExpect(status().isCreated());

		verify(realtimePublisher, never()).sendToSession(anyString(), any(), any());
	}

	// ---------------------------------------------------------------------
	// お会計で会計待ちになる（US-08 受け入れ条件 4）
	// ---------------------------------------------------------------------

	@Test
	void お会計を呼び出すとテーブルが会計待ちになる() throws Exception {
		call(SESSION_ID, "CHECKOUT").andExpect(status().isCreated());

		assertThat(checkoutRequested(SESSION_ID)).isTrue();
		assertThat(sessionStatus(SESSION_ID)).isEqualTo("OPEN");
	}

	@Test
	void お会計を呼び出すと店舗側に会計待ちになったテーブルの状況を送る() throws Exception {
		call(SESSION_ID, "CHECKOUT").andExpect(status().isCreated());

		ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
		verify(realtimePublisher, times(1)).sendToAdmin(eq(RealtimeMessageType.TABLE_STATUS_CHANGED),
				data.capture());
		assertThat(data.getValue()).isInstanceOf(DashboardTableResponse.class);
		DashboardTableResponse table = (DashboardTableResponse) data.getValue();
		assertThat(table.tableId()).isEqualTo(1);
		assertThat(table.tableName()).isEqualTo("A-1");
		assertThat(table.displayStatus()).isEqualTo(TableDisplayStatus.CHECKOUT_REQUESTED);
		assertThat(table.checkoutRequested()).isTrue();
		assertThat(table.sessionId()).isEqualTo(SESSION_ID);
	}

	@ParameterizedTest
	@ValueSource(strings = { "STAFF", "WATER" })
	void 店員呼び出しとお水では会計待ちにならず_テーブルの状況も送らない(String callType) throws Exception {
		call(SESSION_ID, callType).andExpect(status().isCreated());

		assertThat(checkoutRequested(SESSION_ID)).isFalse();
		verify(realtimePublisher, never()).sendToAdmin(eq(RealtimeMessageType.TABLE_STATUS_CHANGED), any());
	}

	@Test
	void すでに会計待ちのテーブルでお会計を再度呼び出すと_呼び出しは作るがテーブルの状況は送らない() throws Exception {
		call(SESSION_ID, "CHECKOUT").andExpect(status().isCreated());
		clock.advance(Duration.ofSeconds(31));
		clearInvocations(realtimePublisher);

		call(SESSION_ID, "CHECKOUT").andExpect(status().isCreated());

		assertThat(countCalls()).isEqualTo(2);
		assertThat(checkoutRequested(SESSION_ID)).isTrue();
		verify(realtimePublisher, times(1)).sendToAdmin(eq(RealtimeMessageType.CALL_CREATED), any());
		verify(realtimePublisher, never()).sendToAdmin(eq(RealtimeMessageType.TABLE_STATUS_CHANGED), any());
	}

	@Test
	void 会計待ちのテーブルでも店員呼び出しとお水はできる() throws Exception {
		call(SESSION_ID, "CHECKOUT").andExpect(status().isCreated());

		call(SESSION_ID, "STAFF").andExpect(status().isCreated());
		call(SESSION_ID, "WATER").andExpect(status().isCreated());

		assertThat(countCalls()).isEqualTo(3);
		assertThat(checkoutRequested(SESSION_ID)).isTrue();
	}

	// ---------------------------------------------------------------------
	// 再送間隔（US-08 受け入れ条件 3）
	// ---------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(longs = { 0, 1, 29, 30 })
	void 前回から30秒以内に同じ種別を再度呼び出すと429で呼び出しを作らない(long elapsedSeconds) throws Exception {
		call(SESSION_ID, "STAFF").andExpect(status().isCreated());
		clock.advance(Duration.ofSeconds(elapsedSeconds));
		clearInvocations(realtimePublisher);

		call(SESSION_ID, "STAFF")
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("CALL_TOO_FREQUENT"))
				.andExpect(jsonPath("$.message").value("呼び出し済みです。しばらくお待ちください"))
				.andExpect(jsonPath("$.data").value(nullValue()));

		assertThat(countCalls()).isEqualTo(1);
		verify(realtimePublisher, never()).sendToAdmin(any(), any());
		verify(realtimePublisher, never()).sendToSession(anyString(), any(), any());
	}

	@Test
	void 前回から30秒を過ぎれば同じ種別をもう一度呼び出せる() throws Exception {
		call(SESSION_ID, "WATER").andExpect(status().isCreated());
		clock.advance(Duration.ofSeconds(31));

		call(SESSION_ID, "WATER")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.calledAt").value("2026-11-28T12:00:31+09:00"));
		assertThat(countCalls()).isEqualTo(2);
	}

	@Test
	void 再送間隔は最後に受け付けた呼び出しから数える() throws Exception {
		call(SESSION_ID, "STAFF").andExpect(status().isCreated());
		// 20 秒後の再送は拒否され、拒否された呼び出しは起点にならない
		clock.advance(Duration.ofSeconds(20));
		call(SESSION_ID, "STAFF").andExpect(status().isTooManyRequests());
		// 最初の呼び出しから 31 秒後
		clock.advance(Duration.ofSeconds(11));

		call(SESSION_ID, "STAFF").andExpect(status().isCreated());
		assertThat(countCalls()).isEqualTo(2);
	}

	@Test
	void お会計の再送も429で拒否する() throws Exception {
		call(SESSION_ID, "CHECKOUT").andExpect(status().isCreated());
		clock.advance(Duration.ofSeconds(10));

		call(SESSION_ID, "CHECKOUT")
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("CALL_TOO_FREQUENT"));
		assertThat(countCalls()).isEqualTo(1);
	}

	@Test
	void 再送間隔内でも種別が違えば呼び出せる() throws Exception {
		call(SESSION_ID, "STAFF").andExpect(status().isCreated());
		call(SESSION_ID, "WATER").andExpect(status().isCreated());
		call(SESSION_ID, "CHECKOUT").andExpect(status().isCreated());

		assertThat(countCalls()).isEqualTo(3);
	}

	@Test
	void 再送間隔内でも別のテーブルの呼び出しには妨げられない() throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, "OPEN");
		call(SESSION_ID, "STAFF").andExpect(status().isCreated());

		call(2, "STAFF").andExpect(status().isCreated());
		assertThat(countCalls()).isEqualTo(2);
	}

	@Test
	void 同じテーブルの前の利用セッションの呼び出しには妨げられない() throws Exception {
		// 前の客がお会計を呼び出して会計済みになり、10 秒後に次の客が利用を始めた
		insertSession(9, 1, "PAID");
		jdbcTemplate.update("INSERT INTO staff_calls (session_id, call_type, called_at) VALUES (?, ?, ?)",
				9, "CHECKOUT", "2026-11-28 11:59:50");

		call(SESSION_ID, "CHECKOUT").andExpect(status().isCreated());
		assertThat(countCalls()).isEqualTo(2);
	}

	@Test
	void 同じ利用セッションの別の端末からの再送も429() throws Exception {
		// 同じテーブルの端末は同じセッショントークンを使う
		call(SESSION_ID, "STAFF").andExpect(status().isCreated());

		call(sessionToken(SESSION_ID), "STAFF").andExpect(status().isTooManyRequests());
		assertThat(countCalls()).isEqualTo(1);
	}

	@Test
	void 同時に同じ種別を呼び出しても作られるのは1件だけ() throws Exception {
		int threads = 5;
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Integer>> results = new ArrayList<>();
		try {
			for (int i = 0; i < threads; i++) {
				Callable<Integer> task = () -> {
					start.await();
					return call(SESSION_ID, "STAFF").andReturn().getResponse().getStatus();
				};
				results.add(executor.submit(task));
			}
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> result : results) {
				statuses.add(result.get(30, TimeUnit.SECONDS));
			}
			assertThat(statuses).containsOnly(201, 429);
			assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
		} finally {
			executor.shutdownNow();
		}
		assertThat(countCalls()).isEqualTo(1);
		verify(realtimePublisher, times(1)).sendToAdmin(eq(RealtimeMessageType.CALL_CREATED), any());
	}

	// ---------------------------------------------------------------------
	// 入力チェック（API 詳細仕様 1.3、4.11）
	// ---------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = {
			"{}",
			"{\"callType\":null}",
			"{\"callType\":\"\"}",
			"{\"callType\":\"FOOD\"}",
			"{\"callType\":\"staff\"}",
			"{\"callType\":1}",
			"not json" })
	void 呼び出し種別が無いか不正なら400で呼び出しを作らない(String body) throws Exception {
		mockMvc.perform(post(CALLS).header(SESSION_TOKEN_HEADER, sessionToken(SESSION_ID))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value(notNullValue()))
				.andExpect(jsonPath("$.data.fields[0].message").value(notNullValue()));

		assertThat(countCalls()).isZero();
		assertThat(checkoutRequested(SESSION_ID)).isFalse();
		verify(realtimePublisher, never()).sendToAdmin(any(), any());
	}

	@Test
	void ボディが無ければ400() throws Exception {
		mockMvc.perform(post(CALLS).header(SESSION_TOKEN_HEADER, sessionToken(SESSION_ID))
				.contentType(MediaType.APPLICATION_JSON))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		assertThat(countCalls()).isZero();
	}

	// ---------------------------------------------------------------------
	// 認証（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@Test
	void セッショントークンが無ければ401() throws Exception {
		mockMvc.perform(post(CALLS).contentType(MediaType.APPLICATION_JSON).content("{\"callType\":\"STAFF\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.data").value(nullValue()));
		assertThat(countCalls()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "unknown-session-token0", " ", "token00000000000000001" })
	void 存在しないセッショントークンなら401(String token) throws Exception {
		call(token, "STAFF")
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.data").value(nullValue()));
		assertThat(countCalls()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "PAID", "FORCE_CLOSED" })
	void 終了した利用セッションなら410で呼び出しを作らない(String sessionStatus) throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, sessionStatus);

		call(2, "CHECKOUT")
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("SESSION_CLOSED"))
				.andExpect(jsonPath("$.data").value(nullValue()));

		assertThat(countCalls()).isZero();
		assertThat(checkoutRequested(2)).isFalse();
		verify(realtimePublisher, never()).sendToAdmin(any(), any());
	}

	// ---------------------------------------------------------------------
	// テストデータ
	// ---------------------------------------------------------------------

	private ResultActions call(long sessionId, String callType) throws Exception {
		return call(sessionToken(sessionId), callType);
	}

	private ResultActions call(String token, String callType) throws Exception {
		return mockMvc.perform(post(CALLS).header(SESSION_TOKEN_HEADER, token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"callType\":\"" + callType + "\"}"));
	}

	private int countCalls() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM staff_calls", Integer.class);
	}

	private boolean checkoutRequested(long sessionId) {
		return jdbcTemplate.queryForObject("SELECT checkout_requested FROM table_sessions WHERE id = ?",
				Boolean.class, sessionId);
	}

	private String sessionStatus(long sessionId) {
		return jdbcTemplate.queryForObject("SELECT status FROM table_sessions WHERE id = ?", String.class,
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
}
