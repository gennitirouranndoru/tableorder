package com.mikazuki.tableorder.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.mikazuki.tableorder.TestcontainersConfiguration;
import com.mikazuki.tableorder.realtime.RealtimeMessage;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;

/**
 * カート画面（SC-C-04）から呼ぶカートの取得・数量変更・削除 API（F-C-04、US-04、API 詳細仕様 2.3・4.5・4.7・4.8）。
 * 追加 API（4.6）は CartControllerTest で確かめる。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CartEditControllerTest {

	private static final String CART = "/api/customer/cart";
	private static final String CART_ITEMS = "/api/customer/cart/items/";
	private static final String SESSION_TOKEN_HEADER = "X-Session-Token";
	/** テーブル 1 の利用中のセッション */
	private static final long SESSION_ID = 1;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	/** WebSocket の送信内容を確かめる。送信そのものは実際に行う */
	@MockitoSpyBean
	private SimpMessagingTemplate messagingTemplate;

	@BeforeEach
	void setUp() {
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
		insertDish(11, "三日月バーガー", 980, "/images/crescent-burger.webp");
		insertDish(21, "ポテト", 350, null);
		insertDish(31, "コーラ", 300, null);
	}

	// ---------------------------------------------------------------------
	// カートの取得（API 詳細仕様 2.3、4.5、US-04 受け入れ条件 3）
	// ---------------------------------------------------------------------

	@Test
	void 空のカートは項目なし_合計0円_税0円で返す() throws Exception {
		getCart(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.items", hasSize(0)))
				.andExpect(jsonPath("$.data.totalAmount").value(0))
				.andExpect(jsonPath("$.data.taxAmount").value(0));
	}

	@Test
	void 商品ごとの小計と税込合計_内消費税額を追加した順に返す() throws Exception {
		insertCartItem(SESSION_ID, 21, 3);
		insertCartItem(SESSION_ID, 11, 2);

		// 合計 350×3 + 980×2 = 3010、税 floor(3010×10÷110) = 273
		getCart(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[*].dishId", contains(21, 11)))
				.andExpect(jsonPath("$.data.items[0].dishName").value("ポテト"))
				.andExpect(jsonPath("$.data.items[0].price").value(350))
				.andExpect(jsonPath("$.data.items[0].imageUrl").value(nullValue()))
				.andExpect(jsonPath("$.data.items[0].quantity").value(3))
				.andExpect(jsonPath("$.data.items[0].subtotal").value(1050))
				.andExpect(jsonPath("$.data.items[0].soldOut").value(false))
				.andExpect(jsonPath("$.data.items[0].visible").value(true))
				.andExpect(jsonPath("$.data.items[0].deleted").value(false))
				.andExpect(jsonPath("$.data.items[1].imageUrl").value("/images/crescent-burger.webp"))
				.andExpect(jsonPath("$.data.items[1].subtotal").value(1960))
				.andExpect(jsonPath("$.data.totalAmount").value(3010))
				.andExpect(jsonPath("$.data.taxAmount").value(273));
	}

	@Test
	void カートに入れた後に売り切れ_非表示_削除になった商品も状態付きで返す() throws Exception {
		insertCartItem(SESSION_ID, 11, 1);
		insertCartItem(SESSION_ID, 21, 1);
		insertCartItem(SESSION_ID, 31, 1);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE WHERE id = 21");
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 31");

		getCart(SESSION_ID)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items", hasSize(3)))
				.andExpect(jsonPath("$.data.items[0].soldOut").value(true))
				.andExpect(jsonPath("$.data.items[1].visible").value(false))
				.andExpect(jsonPath("$.data.items[2].deleted").value(true))
				.andExpect(jsonPath("$.data.totalAmount").value(1630));
	}

	@Test
	void 商品名と価格は現在の値を返す() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		jdbcTemplate.update("UPDATE dishes SET name = '新三日月バーガー', price = 1000 WHERE id = 11");

		getCart(SESSION_ID)
				.andExpect(jsonPath("$.data.items[0].dishName").value("新三日月バーガー"))
				.andExpect(jsonPath("$.data.items[0].price").value(1000))
				.andExpect(jsonPath("$.data.items[0].subtotal").value(2000))
				.andExpect(jsonPath("$.data.totalAmount").value(2000))
				.andExpect(jsonPath("$.data.taxAmount").value(181));
	}

	@Test
	void 他の利用セッションのカートは含めない() throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, "OPEN");
		insertCartItem(SESSION_ID, 11, 1);
		insertCartItem(2, 21, 5);

		getCart(SESSION_ID)
				.andExpect(jsonPath("$.data.items[*].dishId", contains(11)))
				.andExpect(jsonPath("$.data.totalAmount").value(980));
	}

	@Test
	void 会計待ちでも取得できる() throws Exception {
		jdbcTemplate.update("UPDATE table_sessions SET checkout_requested = TRUE WHERE id = ?", SESSION_ID);
		insertCartItem(SESSION_ID, 11, 1);

		getCart(SESSION_ID).andExpect(status().isOk()).andExpect(jsonPath("$.data.items", hasSize(1)));
	}

	@Test
	void 取得ではメッセージを送らない() throws Exception {
		insertCartItem(SESSION_ID, 11, 1);
		clearInvocations(messagingTemplate);

		getCart(SESSION_ID).andExpect(status().isOk());

		verifyNoMessageSent();
	}

	// ---------------------------------------------------------------------
	// 数量の変更（API 詳細仕様 4.7、US-04 受け入れ条件 2）
	// ---------------------------------------------------------------------

	@Test
	void 数量を変更後の値にして_カート全体を返す() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		insertCartItem(SESSION_ID, 21, 1);

		updateQuantity(SESSION_ID, 11, 5)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.items[*].dishId", contains(11, 21)))
				.andExpect(jsonPath("$.data.items[0].quantity").value(5))
				.andExpect(jsonPath("$.data.items[0].subtotal").value(4900))
				.andExpect(jsonPath("$.data.totalAmount").value(5250))
				.andExpect(jsonPath("$.data.taxAmount").value(477));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(
				Map.of("dish_id", 11L, "quantity", 5), Map.of("dish_id", 21L, "quantity", 1));
	}

	@Test
	void 数量を減らしても追加した順は変わらない() throws Exception {
		insertCartItem(SESSION_ID, 11, 5);
		insertCartItem(SESSION_ID, 21, 1);

		updateQuantity(SESSION_ID, 11, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[*].dishId", contains(11, 21)))
				.andExpect(jsonPath("$.data.items[0].quantity").value(1));
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 20 })
	void 数量は1と20を受け付ける(int quantity) throws Exception {
		insertCartItem(SESSION_ID, 11, 3);

		updateQuantity(SESSION_ID, 11, quantity)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].quantity").value(quantity));
	}

	@Test
	void 今と同じ数量を指定しても成功する() throws Exception {
		insertCartItem(SESSION_ID, 11, 3);

		updateQuantity(SESSION_ID, 11, 3)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].quantity").value(3));
	}

	@ParameterizedTest
	@ValueSource(ints = { 0, -1, 21 })
	void 数量が1から20の範囲外なら変更しない(int quantity) throws Exception {
		insertCartItem(SESSION_ID, 11, 3);

		updateQuantity(SESSION_ID, 11, quantity)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("quantity"));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 3));
	}

	@ParameterizedTest
	@ValueSource(strings = { "{}", "{\"quantity\": null}", "{\"quantity\": \"abc\"}", "{\"quantity\": 1.5}" })
	void 数量が無いか整数でなければ変更しない(String body) throws Exception {
		insertCartItem(SESSION_ID, 11, 3);

		patchItem(sessionToken(SESSION_ID), 11, body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 3));
	}

	@Test
	void カートに無い商品なら変更しない() throws Exception {
		insertCartItem(SESSION_ID, 11, 3);

		updateQuantity(SESSION_ID, 21, 2)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.data").value(nullValue()));
		updateQuantity(SESSION_ID, 999, 2).andExpect(status().isNotFound());
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 3));
	}

	@Test
	void 他の利用セッションのカートにある商品は変更しない() throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, "OPEN");
		insertCartItem(2, 11, 3);

		updateQuantity(SESSION_ID, 11, 5).andExpect(status().isNotFound());
		assertThat(cartQuantities(2)).containsExactly(Map.of("dish_id", 11L, "quantity", 3));
	}

	@Test
	void 売り切れになった商品でも数量を変更できる() throws Exception {
		insertCartItem(SESSION_ID, 11, 3);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");

		updateQuantity(SESSION_ID, 11, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].quantity").value(1))
				.andExpect(jsonPath("$.data.items[0].soldOut").value(true));
	}

	@Test
	void 数量を変更すると同じ利用セッションのトピックにカート全体を送る() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		insertCartItem(SESSION_ID, 21, 1);
		clearInvocations(messagingTemplate);

		updateQuantity(SESSION_ID, 11, 4).andExpect(status().isOk());

		RealtimeMessage message = captureSentMessage("/topic/sessions/" + sessionToken(SESSION_ID));
		assertThat(message.type()).isEqualTo(RealtimeMessageType.CART_UPDATED);
		CartResponse cart = (CartResponse) message.data();
		assertThat(cart.items()).extracting(CartItemResponse::dishId).containsExactly(11L, 21L);
		assertThat(cart.items()).extracting(CartItemResponse::quantity).containsExactly(4, 1);
		assertThat(cart.totalAmount()).isEqualTo(4270);
		assertThat(cart.taxAmount()).isEqualTo(388);
		verify(messagingTemplate, times(1)).convertAndSend(anyString(), any(Object.class));
	}

	@Test
	void 数量の変更に失敗したときは送らない() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		clearInvocations(messagingTemplate);

		updateQuantity(SESSION_ID, 11, 21).andExpect(status().isBadRequest());
		updateQuantity(SESSION_ID, 21, 1).andExpect(status().isNotFound());

		verifyNoMessageSent();
	}

	// ---------------------------------------------------------------------
	// 削除（API 詳細仕様 4.8、US-04 受け入れ条件 2）
	// ---------------------------------------------------------------------

	@Test
	void 商品を削除して_残りのカート全体を返す() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		insertCartItem(SESSION_ID, 21, 1);
		insertCartItem(SESSION_ID, 31, 1);

		removeItem(SESSION_ID, 21)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.items[*].dishId", contains(11, 31)))
				.andExpect(jsonPath("$.data.totalAmount").value(2260))
				.andExpect(jsonPath("$.data.taxAmount").value(205));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(
				Map.of("dish_id", 11L, "quantity", 2), Map.of("dish_id", 31L, "quantity", 1));
	}

	@Test
	void 最後の商品を削除すると空のカートを返す() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);

		removeItem(SESSION_ID, 11)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items", hasSize(0)))
				.andExpect(jsonPath("$.data.totalAmount").value(0))
				.andExpect(jsonPath("$.data.taxAmount").value(0));
	}

	@Test
	void カートに無い商品なら削除しない() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);

		removeItem(SESSION_ID, 21)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(cartQuantities(SESSION_ID)).hasSize(1);
	}

	@Test
	void 同じ商品を2回削除すると2回目はNOT_FOUND() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);

		removeItem(SESSION_ID, 11).andExpect(status().isOk());
		removeItem(SESSION_ID, 11).andExpect(status().isNotFound());
	}

	@Test
	void 他の利用セッションのカートにある商品は削除しない() throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, "OPEN");
		insertCartItem(2, 11, 3);

		removeItem(SESSION_ID, 11).andExpect(status().isNotFound());
		assertThat(cartQuantities(2)).hasSize(1);
	}

	@Test
	void 売り切れや削除済みになった商品も削除できる() throws Exception {
		insertCartItem(SESSION_ID, 11, 1);
		insertCartItem(SESSION_ID, 21, 1);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 21");

		removeItem(SESSION_ID, 11).andExpect(status().isOk());
		removeItem(SESSION_ID, 21).andExpect(status().isOk()).andExpect(jsonPath("$.data.items", hasSize(0)));
	}

	@Test
	void 削除すると同じ利用セッションのトピックにカート全体を送る() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		insertCartItem(SESSION_ID, 21, 1);
		clearInvocations(messagingTemplate);

		removeItem(SESSION_ID, 11).andExpect(status().isOk());

		RealtimeMessage message = captureSentMessage("/topic/sessions/" + sessionToken(SESSION_ID));
		assertThat(message.type()).isEqualTo(RealtimeMessageType.CART_UPDATED);
		CartResponse cart = (CartResponse) message.data();
		assertThat(cart.items()).extracting(CartItemResponse::dishId).containsExactly(21L);
		assertThat(cart.totalAmount()).isEqualTo(350);
		verify(messagingTemplate, times(1)).convertAndSend(anyString(), any(Object.class));
	}

	@Test
	void 削除に失敗したときは送らない() throws Exception {
		clearInvocations(messagingTemplate);

		removeItem(SESSION_ID, 11).andExpect(status().isNotFound());

		verifyNoMessageSent();
	}

	// ---------------------------------------------------------------------
	// セッショントークン（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@Test
	void セッショントークンが無ければ401() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);

		mockMvc.perform(get(CART))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(patch(CART_ITEMS + 11).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\": 5}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete(CART_ITEMS + 11)).andExpect(status().isUnauthorized());
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 2));
	}

	@ParameterizedTest
	@ValueSource(strings = { "unknown-session-token0", " ", "token00000000000000001" })
	void 存在しないセッショントークンなら401(String token) throws Exception {
		insertCartItem(SESSION_ID, 11, 2);

		getCart(token).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		patchItem(token, 11, "{\"quantity\": 5}").andExpect(status().isUnauthorized());
		removeItem(token, 11).andExpect(status().isUnauthorized());
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 2));
	}

	@ParameterizedTest
	@ValueSource(strings = { "PAID", "FORCE_CLOSED" })
	void 終了した利用セッションなら410で_カートを変えず送らない(String sessionStatus) throws Exception {
		insertTable(2, "A-2");
		insertSession(2, 2, sessionStatus);
		insertCartItem(2, 11, 2);
		clearInvocations(messagingTemplate);

		getCart(2).andExpect(status().isGone()).andExpect(jsonPath("$.code").value("SESSION_CLOSED"));
		updateQuantity(2, 11, 5).andExpect(status().isGone()).andExpect(jsonPath("$.code").value("SESSION_CLOSED"));
		removeItem(2, 11).andExpect(status().isGone()).andExpect(jsonPath("$.code").value("SESSION_CLOSED"));

		assertThat(cartQuantities(2)).containsExactly(Map.of("dish_id", 11L, "quantity", 2));
		verifyNoMessageSent();
	}

	@Test
	void 店舗のログインやCSRFトークンが無くても変更できる() throws Exception {
		insertCartItem(SESSION_ID, 11, 2);
		insertCartItem(SESSION_ID, 21, 1);

		updateQuantity(SESSION_ID, 11, 3).andExpect(status().isOk());
		removeItem(SESSION_ID, 21).andExpect(status().isOk());
	}

	// ---------------------------------------------------------------------
	// テストデータ
	// ---------------------------------------------------------------------

	/** 指定したトピックに 1 回だけ送ったメッセージ */
	private RealtimeMessage captureSentMessage(String destination) {
		ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
		verify(messagingTemplate, times(1)).convertAndSend(eq(destination), payload.capture());
		assertThat(payload.getValue()).isInstanceOf(RealtimeMessage.class);
		return (RealtimeMessage) payload.getValue();
	}

	private void verifyNoMessageSent() {
		verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
	}

	private ResultActions getCart(long sessionId) throws Exception {
		return getCart(sessionToken(sessionId));
	}

	private ResultActions getCart(String token) throws Exception {
		return mockMvc.perform(get(CART).header(SESSION_TOKEN_HEADER, token));
	}

	private ResultActions updateQuantity(long sessionId, long dishId, int quantity) throws Exception {
		return patchItem(sessionToken(sessionId), dishId, "{\"quantity\": " + quantity + "}");
	}

	private ResultActions patchItem(String token, long dishId, String body) throws Exception {
		return mockMvc.perform(patch(CART_ITEMS + dishId)
				.header(SESSION_TOKEN_HEADER, token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private ResultActions removeItem(long sessionId, long dishId) throws Exception {
		return removeItem(sessionToken(sessionId), dishId);
	}

	private ResultActions removeItem(String token, long dishId) throws Exception {
		return mockMvc.perform(delete(CART_ITEMS + dishId).header(SESSION_TOKEN_HEADER, token));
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

	private void insertDish(long id, String name, int price, String imageUrl) {
		jdbcTemplate.update("""
				INSERT INTO dishes (id, category_id, name, price, image_url, sort_order)
				VALUES (?, 1, ?, ?, ?, 1)
				""", id, name, price, imageUrl);
	}

	private void insertCartItem(long sessionId, long dishId, int quantity) {
		jdbcTemplate.update("INSERT INTO cart_items (session_id, dish_id, quantity) VALUES (?, ?, ?)",
				sessionId, dishId, quantity);
	}

	/** DB に保存されたカートの商品と数量（追加した順） */
	private List<Map<String, Object>> cartQuantities(long sessionId) {
		return jdbcTemplate.queryForList(
				"SELECT dish_id, quantity FROM cart_items WHERE session_id = ? ORDER BY id", sessionId);
	}
}
