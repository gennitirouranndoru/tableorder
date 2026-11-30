package com.mikazuki.tableorder.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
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

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.mockito.ArgumentCaptor;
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
 * 商品詳細（SC-C-03）から呼ぶカートへの追加 API（F-C-04、US-03、US-04、API 詳細仕様 2.3・4.6）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CartControllerTest {

	private static final String CART_ITEMS = "/api/customer/cart/items";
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
		insertOpenSession(SESSION_ID, 1);
		jdbcTemplate.update("INSERT INTO categories (id, name, sort_order) VALUES (1, 'バーガー', 1)");
	}

	// ---------------------------------------------------------------------
	// 正常系（API 詳細仕様 2.3、4.6）
	// ---------------------------------------------------------------------

	@Test
	void 初めて追加するとカートの項目をすべて返す() throws Exception {
		insertDish(11, "三日月バーガー", 980, "/images/crescent-burger.webp");

		addItem(SESSION_ID, 11, 2)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").isString())
				.andExpect(jsonPath("$.data.items", hasSize(1)))
				.andExpect(jsonPath("$.data.items[0].dishId").value(11))
				.andExpect(jsonPath("$.data.items[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.items[0].price").value(980))
				.andExpect(jsonPath("$.data.items[0].imageUrl").value("/images/crescent-burger.webp"))
				.andExpect(jsonPath("$.data.items[0].quantity").value(2))
				.andExpect(jsonPath("$.data.items[0].subtotal").value(1960))
				.andExpect(jsonPath("$.data.items[0].soldOut").value(false))
				.andExpect(jsonPath("$.data.items[0].visible").value(true))
				.andExpect(jsonPath("$.data.items[0].deleted").value(false))
				.andExpect(jsonPath("$.data.totalAmount").value(1960))
				.andExpect(jsonPath("$.data.taxAmount").value(178));

		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 2));
	}

	@Test
	void 画像が無い商品はimageUrlをnullで返す() throws Exception {
		insertDish(21, "ポテト", 350, null);

		addItem(SESSION_ID, 21, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].imageUrl").value(nullValue()));
	}

	@Test
	void 同じ商品を追加すると数量を加算して1行のままにする() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		addItem(SESSION_ID, 11, 2).andExpect(status().isOk());
		addItem(SESSION_ID, 11, 3)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items", hasSize(1)))
				.andExpect(jsonPath("$.data.items[0].quantity").value(5))
				.andExpect(jsonPath("$.data.items[0].subtotal").value(4900))
				.andExpect(jsonPath("$.data.totalAmount").value(4900));

		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 5));
	}

	@Test
	void 商品は最初に追加した順に並び_加算しても順番は変わらない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertDish(12, "チーズバーガー", 880, null);
		insertDish(21, "ポテト", 350, null);

		addItem(SESSION_ID, 21, 1).andExpect(status().isOk());
		addItem(SESSION_ID, 11, 1).andExpect(status().isOk());
		addItem(SESSION_ID, 12, 1).andExpect(status().isOk());
		addItem(SESSION_ID, 21, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[*].dishId", contains(21, 11, 12)))
				.andExpect(jsonPath("$.data.items[*].quantity", contains(2, 1, 1)));
	}

	@Test
	void 合計金額は小計の合計_内消費税額は合計から切り捨てで逆算する() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertDish(21, "ポテト", 350, null);

		addItem(SESSION_ID, 11, 2).andExpect(status().isOk());
		// 1960 + 1050 = 3010、floor(3010 × 10 ÷ 110) = floor(273.63...) = 273
		addItem(SESSION_ID, 21, 3)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[*].subtotal", contains(1960, 1050)))
				.andExpect(jsonPath("$.data.totalAmount").value(3010))
				.andExpect(jsonPath("$.data.taxAmount").value(273));
	}

	@Test
	void 価格0円の商品は合計0円_税0円で返す() throws Exception {
		insertDish(31, "お冷や", 0, null);

		addItem(SESSION_ID, 31, 3)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].subtotal").value(0))
				.andExpect(jsonPath("$.data.totalAmount").value(0))
				.andExpect(jsonPath("$.data.taxAmount").value(0));
	}

	@Test
	void クライアントが送った金額や未知の項目は使わない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		mockMvc.perform(post(CART_ITEMS)
				.header(SESSION_TOKEN_HEADER, sessionToken(SESSION_ID))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"dishId": 11, "quantity": 2, "price": 1, "subtotal": 2, "totalAmount": 2,
						 "dishName": "改ざん"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.items[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.items[0].price").value(980))
				.andExpect(jsonPath("$.data.items[0].subtotal").value(1960))
				.andExpect(jsonPath("$.data.totalAmount").value(1960));
	}

	@Test
	void カートの商品名と価格は追加時点ではなく現在の値を返す() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertDish(21, "ポテト", 350, null);

		addItem(SESSION_ID, 11, 1).andExpect(status().isOk());
		jdbcTemplate.update("UPDATE dishes SET name = '新・三日月バーガー', price = 1050 WHERE id = 11");

		addItem(SESSION_ID, 21, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].dishName").value("新・三日月バーガー"))
				.andExpect(jsonPath("$.data.items[0].price").value(1050))
				.andExpect(jsonPath("$.data.items[0].subtotal").value(1050))
				.andExpect(jsonPath("$.data.totalAmount").value(1400));
	}

	// ---------------------------------------------------------------------
	// 入力チェック（API 詳細仕様 1.2、1.3、4.6）
	// ---------------------------------------------------------------------

	@Test
	void 数量は1と20を受け付ける() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertDish(21, "ポテト", 350, null);

		addItem(SESSION_ID, 11, 1).andExpect(status().isOk());
		addItem(SESSION_ID, 21, 20)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[*].quantity", contains(1, 20)));
	}

	@ParameterizedTest
	@ValueSource(ints = { 0, -1, 21, 100 })
	void 数量が1から20の範囲外なら追加しない(int quantity) throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		addItem(SESSION_ID, 11, quantity)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.message").isString())
				.andExpect(jsonPath("$.data.fields", hasSize(1)))
				.andExpect(jsonPath("$.data.fields[0].field").value("quantity"))
				.andExpect(jsonPath("$.data.fields[0].message").isString());
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{\"dishId\": 11}",
			"{\"dishId\": 11, \"quantity\": null}" })
	void 数量が無ければ追加しない(String body) throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		send(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[*].field", contains("quantity")));
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{\"quantity\": 1}",
			"{\"dishId\": null, \"quantity\": 1}" })
	void 商品が指定されていなければ追加しない(String body) throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		send(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[*].field", contains("dishId")));
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	@Test
	void 商品と数量の両方が無ければ両方の項目を返す() throws Exception {
		send("{}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[*].field", containsInAnyOrder("dishId", "quantity")));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{\"dishId\": 11, \"quantity\": 1.5}",
			"{\"dishId\": 11, \"quantity\": \"abc\"}",
			"{\"dishId\": \"abc\", \"quantity\": 1}",
			"{\"dishId\": 11.5, \"quantity\": 1}",
			"{\"dishId\": 11, \"quantity\": ",
			"" })
	void 数値として読めない入力なら追加しない(String body) throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		send(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields", hasSize(1)));
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	@Test
	void 存在しない商品なら追加しない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		addItem(SESSION_ID, 999, 1)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("dishId"))
				.andExpect(jsonPath("$.data.fields[0].message").isString());
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	@Test
	void 加算後にちょうど20なら追加できる() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		addItem(SESSION_ID, 11, 18).andExpect(status().isOk());

		addItem(SESSION_ID, 11, 2)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].quantity").value(20));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 20));
	}

	@Test
	void 加算後に20を超えるなら追加せず_カートにある数量を伝える() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		addItem(SESSION_ID, 11, 18).andExpect(status().isOk());

		addItem(SESSION_ID, 11, 3)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields", hasSize(1)))
				.andExpect(jsonPath("$.data.fields[0].field").value("quantity"))
				.andExpect(jsonPath("$.data.fields[0].message", containsString("18")));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 18));
	}

	@Test
	void カートに20個ある商品は1個も追加できない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		addItem(SESSION_ID, 11, 20).andExpect(status().isOk());

		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 20));
	}

	@Test
	void 上限は商品ごとに数え_他の商品の数量は関係しない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertDish(21, "ポテト", 350, null);
		addItem(SESSION_ID, 11, 20).andExpect(status().isOk());

		addItem(SESSION_ID, 21, 20)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[*].quantity", contains(20, 20)));
	}

	// ---------------------------------------------------------------------
	// 追加できない商品（US-03 受け入れ条件 3、API 詳細仕様 1.3、4.6）
	// ---------------------------------------------------------------------

	@Test
	void 売り切れの商品は追加せず_該当商品を返す() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");

		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISH_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").isString())
				.andExpect(jsonPath("$.data.dishes", hasSize(1)))
				.andExpect(jsonPath("$.data.dishes[0].dishId").value(11))
				.andExpect(jsonPath("$.data.dishes[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.dishes[0].soldOut").value(true))
				.andExpect(jsonPath("$.data.dishes[0].visible").value(true))
				.andExpect(jsonPath("$.data.dishes[0].deleted").value(false));
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	@Test
	void 非表示の商品は追加しない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE WHERE id = 11");

		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISH_UNAVAILABLE"))
				.andExpect(jsonPath("$.data.dishes[0].dishId").value(11))
				.andExpect(jsonPath("$.data.dishes[0].soldOut").value(false))
				.andExpect(jsonPath("$.data.dishes[0].visible").value(false))
				.andExpect(jsonPath("$.data.dishes[0].deleted").value(false));
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	@Test
	void 論理削除した商品は追加しない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 11");

		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISH_UNAVAILABLE"))
				.andExpect(jsonPath("$.data.dishes[0].dishId").value(11))
				.andExpect(jsonPath("$.data.dishes[0].soldOut").value(false))
				.andExpect(jsonPath("$.data.dishes[0].visible").value(true))
				.andExpect(jsonPath("$.data.dishes[0].deleted").value(true));
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	@Test
	void 売り切れかつ非表示の商品は両方の状態を返す() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE, visible = FALSE WHERE id = 11");

		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISH_UNAVAILABLE"))
				.andExpect(jsonPath("$.data.dishes[0].soldOut").value(true))
				.andExpect(jsonPath("$.data.dishes[0].visible").value(false))
				.andExpect(jsonPath("$.data.dishes[0].deleted").value(false));
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	@Test
	void カートに入れた後に売り切れになった商品は追加せず_カートの数量も変えない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		addItem(SESSION_ID, 11, 2).andExpect(status().isOk());
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");

		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DISH_UNAVAILABLE"));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 2));
	}

	@Test
	void 他の商品が売り切れでも追加できる() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertDish(21, "ポテト", 350, null);
		addItem(SESSION_ID, 11, 1).andExpect(status().isOk());
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");

		// カートに売り切れの商品が残っていても、別の商品は追加でき、カートには売り切れとして返す
		addItem(SESSION_ID, 21, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[*].dishId", contains(11, 21)))
				.andExpect(jsonPath("$.data.items[*].soldOut", contains(true, false)));
	}

	@Test
	void 売り切れを解除すると追加できる() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");
		addItem(SESSION_ID, 11, 1).andExpect(status().isConflict());

		jdbcTemplate.update("UPDATE dishes SET sold_out = FALSE WHERE id = 11");
		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].quantity").value(1));
	}

	@Test
	void 数量が範囲外かつ売り切れなら入力エラーを返す() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");

		addItem(SESSION_ID, 11, 21)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		assertThat(cartQuantities(SESSION_ID)).isEmpty();
	}

	// ---------------------------------------------------------------------
	// 認証と利用セッション（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@Test
	void セッショントークンが無ければ追加しない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		mockMvc.perform(post(CART_ITEMS)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"dishId\": 11, \"quantity\": 1}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.message").isString())
				.andExpect(jsonPath("$.data").value(nullValue()));
		assertThat(countCartItems()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " ", "unknown-session-token0", "session999999999999999" })
	void 存在しないセッショントークンなら追加しない(String token) throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		addItem(token, 11, 1)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		assertThat(countCartItems()).isZero();
	}

	@Test
	void テーブルトークンをセッショントークンとして送っても追加しない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		addItem(String.format("token%017d", 1), 11, 1)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		assertThat(countCartItems()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = { "PAID", "FORCE_CLOSED" })
	void 終了した利用セッションでは追加しない(String status) throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertTable(2, "A-2");
		insertClosedSession(2, 2, status);

		addItem(2, 11, 1)
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("SESSION_CLOSED"))
				.andExpect(jsonPath("$.message").isString())
				.andExpect(jsonPath("$.data").value(nullValue()));
		assertThat(countCartItems()).isZero();
	}

	@Test
	void 利用中に会計済みにされた後は追加できない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		addItem(SESSION_ID, 11, 1).andExpect(status().isOk());
		jdbcTemplate.update("UPDATE table_sessions SET status = 'PAID', closed_at = '2026-11-28 12:00:00' WHERE id = ?",
				SESSION_ID);

		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("SESSION_CLOSED"));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 1));
	}

	@Test
	void 会計待ちのテーブルでも追加できる() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		jdbcTemplate.update("UPDATE table_sessions SET checkout_requested = TRUE WHERE id = ?", SESSION_ID);

		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"));
		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 1));
	}

	@Test
	void 店舗のログインやCSRFトークンが無くても追加できる() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);

		// 顧客 API は Cookie も CSRF も使わない（API 詳細仕様 1.1）。addItem はヘッダーのセッショントークンだけを付ける
		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isOk());
	}

	// ---------------------------------------------------------------------
	// テーブルごとのカート（US-04）
	// ---------------------------------------------------------------------

	@Test
	void カートは利用セッションごとに分かれ_他のテーブルの商品は含めない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertDish(21, "ポテト", 350, null);
		insertTable(2, "A-2");
		insertOpenSession(2, 2);

		addItem(2, 11, 5).andExpect(status().isOk());
		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items", hasSize(1)))
				.andExpect(jsonPath("$.data.items[0].quantity").value(1))
				.andExpect(jsonPath("$.data.totalAmount").value(980));
		addItem(2, 21, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[*].dishId", contains(11, 21)))
				.andExpect(jsonPath("$.data.items[*].quantity", contains(5, 1)));

		assertThat(cartQuantities(SESSION_ID)).containsExactly(Map.of("dish_id", 11L, "quantity", 1));
		assertThat(cartQuantities(2)).containsExactly(
				Map.of("dish_id", 11L, "quantity", 5), Map.of("dish_id", 21L, "quantity", 1));
	}

	@Test
	void 数量の上限は利用セッションごとに数える() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertTable(2, "A-2");
		insertOpenSession(2, 2);

		addItem(2, 11, 20).andExpect(status().isOk());
		addItem(SESSION_ID, 11, 20)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].quantity").value(20));
	}

	@Test
	void 同じテーブルの以前の利用のカートは含めない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		// テーブル 1 の会計済みのセッションにカートが残っていても、今の利用には含めない
		insertClosedSession(3, 1, "PAID");
		jdbcTemplate.update("INSERT INTO cart_items (session_id, dish_id, quantity) VALUES (3, 11, 4)");

		addItem(SESSION_ID, 11, 1)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items", hasSize(1)))
				.andExpect(jsonPath("$.data.items[0].quantity").value(1));
		assertThat(cartQuantities(3)).containsExactly(Map.of("dish_id", 11L, "quantity", 4));
	}

	// ---------------------------------------------------------------------
	// 他の端末への反映（US-04 受け入れ条件 1、技術設計書 10.2・10.3）
	// ---------------------------------------------------------------------

	@Test
	void 追加すると同じ利用セッションのトピックにカート全体を送る() throws Exception {
		insertDish(11, "三日月バーガー", 980, "/images/crescent-burger.webp");
		insertDish(21, "ポテト", 350, null);
		addItem(SESSION_ID, 11, 2).andExpect(status().isOk());
		clearInvocations(messagingTemplate);

		addItem(SESSION_ID, 21, 3).andExpect(status().isOk());

		RealtimeMessage message = captureSentMessage("/topic/sessions/" + sessionToken(SESSION_ID));
		assertThat(message.type()).isEqualTo(RealtimeMessageType.CART_UPDATED);
		// 差分ではなくカート全体（API のレスポンスと同じ形）
		assertThat(message.data()).isInstanceOf(CartResponse.class);
		CartResponse cart = (CartResponse) message.data();
		assertThat(cart.items()).extracting(CartItemResponse::dishId).containsExactly(11L, 21L);
		assertThat(cart.items()).extracting(CartItemResponse::quantity).containsExactly(2, 3);
		assertThat(cart.items().get(0)).isEqualTo(new CartItemResponse(11, "三日月バーガー", 980,
				"/images/crescent-burger.webp", 2, 1960, false, true, false));
		assertThat(cart.totalAmount()).isEqualTo(3010);
		assertThat(cart.taxAmount()).isEqualTo(273);
	}

	@Test
	void 送るのは自分の利用セッションのトピックだけ() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertTable(2, "A-2");
		insertOpenSession(2, 2);
		clearInvocations(messagingTemplate);

		addItem(SESSION_ID, 11, 1).andExpect(status().isOk());

		verify(messagingTemplate, times(1)).convertAndSend(anyString(), any(Object.class));
		verify(messagingTemplate).convertAndSend(eq("/topic/sessions/" + sessionToken(SESSION_ID)),
				any(Object.class));
		verify(messagingTemplate, never()).convertAndSend(eq("/topic/sessions/" + sessionToken(2)),
				any(Object.class));
		verify(messagingTemplate, never()).convertAndSend(eq("/topic/admin"), any(Object.class));
	}

	@Test
	void 数量を加算したときも加算後のカートを送る() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		addItem(SESSION_ID, 11, 2).andExpect(status().isOk());
		clearInvocations(messagingTemplate);

		addItem(SESSION_ID, 11, 3).andExpect(status().isOk());

		CartResponse cart = (CartResponse) captureSentMessage("/topic/sessions/" + sessionToken(SESSION_ID)).data();
		assertThat(cart.items()).hasSize(1);
		assertThat(cart.items().get(0).quantity()).isEqualTo(5);
		assertThat(cart.totalAmount()).isEqualTo(4900);
	}

	@Test
	void 入力エラーのときは送らない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		addItem(SESSION_ID, 11, 18).andExpect(status().isOk());
		clearInvocations(messagingTemplate);

		addItem(SESSION_ID, 11, 0).andExpect(status().isBadRequest());
		addItem(SESSION_ID, 11, 3).andExpect(status().isBadRequest());
		addItem(SESSION_ID, 999, 1).andExpect(status().isBadRequest());

		verifyNoMessageSent();
	}

	@Test
	void 追加できない商品のときは送らない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");
		clearInvocations(messagingTemplate);

		addItem(SESSION_ID, 11, 1).andExpect(status().isConflict());

		verifyNoMessageSent();
	}

	@Test
	void トークンが無効か利用が終了しているときは送らない() throws Exception {
		insertDish(11, "三日月バーガー", 980, null);
		insertTable(2, "A-2");
		insertClosedSession(2, 2, "PAID");
		clearInvocations(messagingTemplate);

		addItem("unknown-session-token0", 11, 1).andExpect(status().isUnauthorized());
		addItem(2, 11, 1).andExpect(status().isGone());

		verifyNoMessageSent();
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

	private ResultActions addItem(String sessionToken, long dishId, int quantity) throws Exception {
		return mockMvc.perform(post(CART_ITEMS)
				.header(SESSION_TOKEN_HEADER, sessionToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"dishId\": " + dishId + ", \"quantity\": " + quantity + "}"));
	}

	private void insertClosedSession(long id, long tableId, String status) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, 2, ?, FALSE, '2026-11-28 10:00:00', '2026-11-28 11:00:00')
				""", id, sessionToken(id), tableId, status);
	}

	private int countCartItems() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cart_items", Integer.class);
	}

	private ResultActions send(String body) throws Exception {
		return mockMvc.perform(post(CART_ITEMS)
				.header(SESSION_TOKEN_HEADER, sessionToken(SESSION_ID))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private ResultActions addItem(long sessionId, long dishId, int quantity) throws Exception {
		return mockMvc.perform(post(CART_ITEMS)
				.header(SESSION_TOKEN_HEADER, sessionToken(sessionId))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"dishId\": " + dishId + ", \"quantity\": " + quantity + "}"));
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

	private void insertDish(long id, String name, int price, String imageUrl) {
		jdbcTemplate.update("""
				INSERT INTO dishes (id, category_id, name, price, image_url, sort_order)
				VALUES (?, 1, ?, ?, ?, 1)
				""", id, name, price, imageUrl);
	}

	/** DB に保存されたカートの商品と数量（追加した順） */
	private List<Map<String, Object>> cartQuantities(long sessionId) {
		return jdbcTemplate.queryForList(
				"SELECT dish_id, quantity FROM cart_items WHERE session_id = ? ORDER BY id", sessionId);
	}
}
