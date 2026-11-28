package com.mikazuki.tableorder.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Type;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
 * 店舗向けトピックの購読（US-12 受け入れ条件 3、US-15 受け入れ条件 1、技術設計書 10 章）。
 * 通知を送る側（顧客の利用開始・注文・呼び出し）は未実装のため、RealtimePublisher から直接送って確認する。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class AdminTopicSubscriptionTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";

	@Autowired
	private Environment environment;

	@Autowired
	private RealtimePublisher realtimePublisher;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private WebSocketStompClient stompClient;
	private StompSession stompSession;

	@BeforeEach
	void setUp() {
		jdbcTemplate.update(
				"UPDATE admin_account SET failed_login_count = 0, locked_until = NULL, lock_count = 0 WHERE id = 1");
		stompClient = new WebSocketStompClient(new StandardWebSocketClient());
		stompClient.setMessageConverter(new JacksonJsonMessageConverter());
	}

	@AfterEach
	void tearDown() {
		if (stompSession != null && stompSession.isConnected()) {
			stompSession.disconnect();
		}
		stompClient.stop();
	}

	@Test
	void ログイン済みなら店舗向けの通知を受け取れる() throws Exception {
		WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
		headers.add("Cookie", loginAndGetSessionCookie());
		stompSession = connect(headers);
		BlockingQueue<Map<String, Object>> received = subscribe(stompSession);

		Map<String, Object> message = publishUntilReceived(received, Map.of("callId", 1, "callType", "WATER"));

		assertThat(message).isNotNull();
		assertThat(message.get("type")).isEqualTo("CALL_CREATED");
		assertThat(message.get("data")).isEqualTo(Map.of("callId", 1, "callType", "WATER"));
	}

	@Test
	void 未ログインでは店舗向けの通知を受け取れない() throws Exception {
		stompSession = connect(new WebSocketHttpHeaders());
		BlockingQueue<Map<String, Object>> received = subscribe(stompSession);

		Map<String, Object> message = publishUntilReceived(received, Map.of("callId", 1, "callType", "WATER"));

		assertThat(message).isNull();
	}

	@Test
	void 他のオリジンからは接続できない() {
		WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
		headers.add("Cookie", loginAndGetSessionCookie());
		headers.setOrigin("http://evil.example.com");

		assertThatThrownBy(() -> connect(headers)).isNotNull();
	}

	private StompSession connect(WebSocketHttpHeaders headers) throws Exception {
		return stompClient.connectAsync("ws://localhost:" + port() + "/ws", headers,
				new StompSessionHandlerAdapter() {
				}).get(5, TimeUnit.SECONDS);
	}

	private BlockingQueue<Map<String, Object>> subscribe(StompSession session) {
		BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
		session.subscribe("/topic/admin", new StompFrameHandler() {
			@Override
			public Type getPayloadType(StompHeaders headers) {
				return Map.class;
			}

			@Override
			@SuppressWarnings("unchecked")
			public void handleFrame(StompHeaders headers, Object payload) {
				received.add((Map<String, Object>) payload);
			}
		});
		return received;
	}

	// 購読の登録が終わるまでの時間差を吸収するため、受け取るまで（最長 3 秒）繰り返し送る
	private Map<String, Object> publishUntilReceived(BlockingQueue<Map<String, Object>> received, Object data)
			throws InterruptedException {
		for (int i = 0; i < 15; i++) {
			realtimePublisher.sendToAdmin(RealtimeMessageType.CALL_CREATED, data);
			Map<String, Object> message = received.poll(200, TimeUnit.MILLISECONDS);
			if (message != null) {
				return message;
			}
		}
		return null;
	}

	// 画面と同じ手順でログインし、セッション Cookie（JSESSIONID=...）を返す
	private String loginAndGetSessionCookie() {
		try {
			CookieManager cookieManager = new CookieManager();
			HttpClient httpClient = HttpClient.newBuilder().cookieHandler(cookieManager).build();
			String baseUrl = "http://localhost:" + port();

			httpClient.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/admin/auth/me")).GET().build(),
					HttpResponse.BodyHandlers.discarding());
			String csrfToken = cookieValue(cookieManager, "XSRF-TOKEN");

			HttpResponse<String> response = httpClient.send(
					HttpRequest.newBuilder(URI.create(baseUrl + "/api/admin/auth/login"))
							.header("Content-Type", "application/json")
							.header("X-XSRF-TOKEN", csrfToken)
							.POST(HttpRequest.BodyPublishers.ofString(
									"{\"password\":\"" + INITIAL_PASSWORD + "\"}"))
							.build(),
					HttpResponse.BodyHandlers.ofString());
			assertThat(response.statusCode()).isEqualTo(200);
			return "JSESSIONID=" + cookieValue(cookieManager, "JSESSIONID");
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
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
