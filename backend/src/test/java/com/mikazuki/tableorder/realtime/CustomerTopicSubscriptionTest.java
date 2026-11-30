package com.mikazuki.tableorder.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Type;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import com.mikazuki.tableorder.TestcontainersConfiguration;

/**
 * セッション向けトピックの購読と、利用終了の通知（SC-C-07、US-09 受け入れ条件 1、技術設計書 10 章、API 詳細仕様 6）。
 * 顧客の端末は Cookie もログインも持たずに接続し、/topic/sessions/{sessionToken} を購読する。
 * 店舗側で会計済み・強制クローズにすると SESSION_CLOSED を受け取り、利用終了画面に切り替える。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class CustomerTopicSubscriptionTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";
	private static final String SESSION_TOPIC_PREFIX = "/topic/sessions/";
	/** 購読できたことを確かめるために直接送る通知の data */
	private static final Map<String, Object> PROBE = Map.of("probe", true);

	@Autowired
	private Environment environment;

	@Autowired
	private RealtimePublisher realtimePublisher;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private WebSocketStompClient stompClient;
	private final List<StompSession> stompSessions = new ArrayList<>();

	@BeforeEach
	void setUp() {
		jdbcTemplate.update("DELETE FROM staff_calls");
		jdbcTemplate.update("DELETE FROM order_items");
		jdbcTemplate.update("DELETE FROM orders");
		jdbcTemplate.update("DELETE FROM cart_items");
		jdbcTemplate.update("DELETE FROM table_sessions");
		jdbcTemplate.update("DELETE FROM dining_tables");
		jdbcTemplate.update(
				"UPDATE admin_account SET failed_login_count = 0, locked_until = NULL, lock_count = 0 WHERE id = 1");
		insertTable(1, "A-1");
		insertTable(2, "B-1");

		stompClient = new WebSocketStompClient(new StandardWebSocketClient());
		stompClient.setMessageConverter(new JacksonJsonMessageConverter());
	}

	@AfterEach
	void tearDown() {
		for (StompSession session : stompSessions) {
			if (session.isConnected()) {
				session.disconnect();
			}
		}
		stompClient.stop();
	}

	// ---------------------------------------------------------------------
	// SESSION_CLOSED の受信（US-09 受け入れ条件 1）
	// ---------------------------------------------------------------------

	@ParameterizedTest
	@ValueSource(strings = { "checkout", "force-close" })
	void 店舗側で利用を終了すると購読中の顧客端末がSESSION_CLOSEDを受け取る(String closeAction) throws Exception {
		insertOpenSession(30, 1);
		BlockingQueue<Map<String, Object>> received = subscribeAndConfirm(sessionToken(30));

		AdminClient admin = login();
		assertThat(admin.post("/api/admin/sessions/30/" + closeAction)).isEqualTo(200);

		Map<String, Object> message = received.poll(5, TimeUnit.SECONDS);
		assertThat(message).isNotNull();
		assertThat(message.get("type")).isEqualTo("SESSION_CLOSED");
		assertThat(message).containsKey("data");
		assertThat(message.get("data")).isNull();
	}

	@Test
	void 同じ利用セッションの複数の端末がすべてSESSION_CLOSEDを受け取る() throws Exception {
		insertOpenSession(30, 1);
		BlockingQueue<Map<String, Object>> first = subscribeAndConfirm(sessionToken(30));
		BlockingQueue<Map<String, Object>> second = subscribeAndConfirm(sessionToken(30));
		// 2 台目の確認用の通知は同じトピックに送るため、1 台目にも届く。両方そろってから捨てる
		discardProbes(first, second);

		assertThat(login().post("/api/admin/sessions/30/checkout")).isEqualTo(200);

		assertThat(first.poll(5, TimeUnit.SECONDS)).extracting(m -> m.get("type")).isEqualTo("SESSION_CLOSED");
		assertThat(second.poll(5, TimeUnit.SECONDS)).extracting(m -> m.get("type")).isEqualTo("SESSION_CLOSED");
	}

	@Test
	void 他の利用セッションの端末はSESSION_CLOSEDを受け取らない() throws Exception {
		insertOpenSession(30, 1);
		insertOpenSession(40, 2);
		BlockingQueue<Map<String, Object>> closing = subscribeAndConfirm(sessionToken(30));
		BlockingQueue<Map<String, Object>> other = subscribeAndConfirm(sessionToken(40));

		assertThat(login().post("/api/admin/sessions/30/checkout")).isEqualTo(200);

		assertThat(closing.poll(5, TimeUnit.SECONDS)).isNotNull();
		assertThat(other.poll(1, TimeUnit.SECONDS)).isNull();
	}

	@Test
	void すでに終了した利用セッションを会計しようとしても通知しない() throws Exception {
		insertOpenSession(30, 1);
		BlockingQueue<Map<String, Object>> received = subscribeAndConfirm(sessionToken(30));
		AdminClient admin = login();
		assertThat(admin.post("/api/admin/sessions/30/checkout")).isEqualTo(200);
		assertThat(received.poll(5, TimeUnit.SECONDS)).isNotNull();

		// 2 回目は ALREADY_CLOSED で失敗し、SESSION_CLOSED を重ねて送らない
		assertThat(admin.post("/api/admin/sessions/30/checkout")).isNotEqualTo(200);

		assertThat(received.poll(1, TimeUnit.SECONDS)).isNull();
	}

	// ---------------------------------------------------------------------
	// 購読時の権限チェック（技術設計書 10.2）
	// ---------------------------------------------------------------------

	@Test
	void 顧客の端末はCookieもログインも無く自分のセッショントークンのトピックを購読できる() throws Exception {
		insertOpenSession(30, 1);

		BlockingQueue<Map<String, Object>> received = subscribe(connect(), SESSION_TOPIC_PREFIX + sessionToken(30));

		assertThat(publishUntilReceived(received, sessionToken(30))).isNotNull();
	}

	@ParameterizedTest
	@ValueSource(strings = { "unknown-session-token0", "SESSION000000000000030", "token00000000000000001" })
	void 存在しないセッショントークンのトピックは購読できない(String token) throws Exception {
		insertOpenSession(30, 1);

		BlockingQueue<Map<String, Object>> received = subscribe(connect(), SESSION_TOPIC_PREFIX + token);

		assertThat(publishUntilReceived(received, token)).isNull();
	}

	@Test
	void セッショントークンの無いトピックは購読できない() throws Exception {
		BlockingQueue<Map<String, Object>> received = subscribe(connect(), SESSION_TOPIC_PREFIX);

		assertThat(publishUntilReceived(received, "")).isNull();
	}

	@Test
	void 顧客の端末は店舗向けトピックを購読できない() throws Exception {
		insertOpenSession(30, 1);

		BlockingQueue<Map<String, Object>> received = subscribe(connect(), "/topic/admin");

		Map<String, Object> message = null;
		for (int i = 0; i < 15 && message == null; i++) {
			realtimePublisher.sendToAdmin(RealtimeMessageType.CALL_CREATED, PROBE);
			message = received.poll(200, TimeUnit.MILLISECONDS);
		}
		assertThat(message).isNull();
	}

	// ---------------------------------------------------------------------
	// テストデータと接続
	// ---------------------------------------------------------------------

	/** 顧客の端末と同じく、Cookie を付けずに接続する */
	private StompSession connect() throws Exception {
		StompSession session = stompClient.connectAsync("ws://localhost:" + port() + "/ws",
				new WebSocketHttpHeaders(), new StompSessionHandlerAdapter() {
				}).get(5, TimeUnit.SECONDS);
		stompSessions.add(session);
		return session;
	}

	private BlockingQueue<Map<String, Object>> subscribe(StompSession session, String destination) {
		BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
		session.subscribe(destination, new StompFrameHandler() {
			@Override
			public Type getPayloadType(StompHeaders headers) {
				return Map.class;
			}

			@Override
			@SuppressWarnings("unchecked")
			public void handleFrame(StompHeaders headers, Object payload) {
				// data が null のメッセージも受け取れるよう、HashMap に移す
				received.add(new HashMap<>((Map<String, Object>) payload));
			}
		});
		return received;
	}

	/** 購読し、購読の登録が終わったことを確かめてから、確認用の通知を取り除いて返す */
	private BlockingQueue<Map<String, Object>> subscribeAndConfirm(String sessionToken) throws Exception {
		BlockingQueue<Map<String, Object>> received = subscribe(connect(), SESSION_TOPIC_PREFIX + sessionToken);
		assertThat(publishUntilReceived(received, sessionToken)).as("購読できること").isNotNull();
		discardProbes(received);
		return received;
	}

	/** 繰り返し送った確認用の通知が遅れて届く分を待ってから捨てる */
	@SafeVarargs
	private static void discardProbes(BlockingQueue<Map<String, Object>>... queues) throws InterruptedException {
		Thread.sleep(300);
		for (BlockingQueue<Map<String, Object>> queue : queues) {
			queue.clear();
		}
	}

	// 購読の登録が終わるまでの時間差を吸収するため、受け取るまで（最長 3 秒）繰り返し送る
	private Map<String, Object> publishUntilReceived(BlockingQueue<Map<String, Object>> received, String sessionToken)
			throws InterruptedException {
		for (int i = 0; i < 15; i++) {
			realtimePublisher.sendToSession(sessionToken, RealtimeMessageType.CART_UPDATED, PROBE);
			Map<String, Object> message = received.poll(200, TimeUnit.MILLISECONDS);
			if (message != null) {
				return message;
			}
		}
		return null;
	}

	private void insertTable(long id, String name) {
		jdbcTemplate.update("INSERT INTO dining_tables (id, name, table_token, deleted) VALUES (?, ?, ?, FALSE)",
				id, name, String.format("token%017d", id));
	}

	private void insertOpenSession(long id, long tableId) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, 2, 'OPEN', FALSE, '2026-11-28 11:00:00', NULL)
				""", id, sessionToken(id), tableId);
	}

	/** セッショントークンは 22 文字 */
	private static String sessionToken(long id) {
		return String.format("session%015d", id);
	}

	/** 画面と同じ手順でログインした店舗側の HTTP クライアント */
	private record AdminClient(HttpClient httpClient, CookieManager cookieManager, String baseUrl) {

		/** CSRF トークンを付けて POST し、HTTP ステータスを返す */
		int post(String path) throws Exception {
			HttpResponse<String> response = httpClient.send(
					HttpRequest.newBuilder(URI.create(baseUrl + path))
							.header("X-XSRF-TOKEN", cookieValue(cookieManager, "XSRF-TOKEN"))
							.POST(HttpRequest.BodyPublishers.noBody())
							.build(),
					HttpResponse.BodyHandlers.ofString());
			return response.statusCode();
		}
	}

	private AdminClient login() throws Exception {
		CookieManager cookieManager = new CookieManager();
		HttpClient httpClient = HttpClient.newBuilder().cookieHandler(cookieManager).build();
		String baseUrl = "http://localhost:" + port();

		httpClient.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/admin/auth/me")).GET().build(),
				HttpResponse.BodyHandlers.discarding());
		HttpResponse<String> response = httpClient.send(
				HttpRequest.newBuilder(URI.create(baseUrl + "/api/admin/auth/login"))
						.header("Content-Type", "application/json")
						.header("X-XSRF-TOKEN", cookieValue(cookieManager, "XSRF-TOKEN"))
						.POST(HttpRequest.BodyPublishers.ofString("{\"password\":\"" + INITIAL_PASSWORD + "\"}"))
						.build(),
				HttpResponse.BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(200);
		return new AdminClient(httpClient, cookieManager, baseUrl);
	}

	private static String cookieValue(CookieManager cookieManager, String name) {
		List<String> values = cookieManager.getCookieStore().getCookies().stream()
				.filter(cookie -> cookie.getName().equals(name))
				.map(cookie -> cookie.getValue())
				.toList();
		assertThat(values).as(name).isNotEmpty();
		return values.getLast();
	}

	private int port() {
		return environment.getRequiredProperty("local.server.port", Integer.class);
	}
}
