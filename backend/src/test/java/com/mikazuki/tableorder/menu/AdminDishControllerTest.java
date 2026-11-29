package com.mikazuki.tableorder.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.mikazuki.tableorder.TestcontainersConfiguration;
import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;

import jakarta.servlet.http.Cookie;

/**
 * メニュー管理画面（SC-S-05）の商品管理 API（F-S-10、US-20、US-21、API 詳細仕様 5.17〜5.22）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminDishControllerTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";
	private static final String CSRF_COOKIE = "XSRF-TOKEN";
	private static final String CSRF_HEADER = "X-XSRF-TOKEN";
	private static final String BASE = "/api/admin/dishes";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private AdminCategoryService adminCategoryService;

	@Autowired
	private AdminDishService adminDishService;

	private MockHttpSession session;
	private Cookie csrfCookie;

	@BeforeEach
	void setUp() throws Exception {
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
		login();
	}

	// ---------------------------------------------------------------------
	// 認証・CSRF（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@Test
	void 未ログインでは商品一覧を取得できない() throws Exception {
		mockMvc.perform(get(BASE))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void CSRFトークンが無いと商品を追加できない() throws Exception {
		insertCategory(1, "バーガー", 1);

		mockMvc.perform(post(BASE).session(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":980}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(countDishes()).isZero();
	}

	@Test
	void CSRFトークンが無いと売り切れを切り替えられない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		mockMvc.perform(patch(BASE + "/11/sold-out").session(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"soldOut\":true}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(dishBoolean(11, "sold_out")).isFalse();
	}

	// ---------------------------------------------------------------------
	// 一覧（API 詳細仕様 5.17）
	// ---------------------------------------------------------------------

	@Test
	void 商品の項目をすべて返す() throws Exception {
		insertCategory(1, "バーガー", 1);
		jdbcTemplate.update("""
				INSERT INTO dishes (id, category_id, name, price, description, image_url, sort_order, visible, sold_out)
				VALUES (11, 1, '三日月バーガー', 980, '粗びきパティ', '/images/crescent.webp', 3, FALSE, TRUE)
				""");

		mockMvc.perform(get(BASE).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.dishes", hasSize(1)))
				.andExpect(jsonPath("$.data.dishes[0].dishId").value(11))
				.andExpect(jsonPath("$.data.dishes[0].categoryId").value(1))
				.andExpect(jsonPath("$.data.dishes[0].categoryName").value("バーガー"))
				.andExpect(jsonPath("$.data.dishes[0].name").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.dishes[0].price").value(980))
				.andExpect(jsonPath("$.data.dishes[0].description").value("粗びきパティ"))
				.andExpect(jsonPath("$.data.dishes[0].imageUrl").value("/images/crescent.webp"))
				.andExpect(jsonPath("$.data.dishes[0].sortOrder").value(3))
				.andExpect(jsonPath("$.data.dishes[0].visible").value(false))
				.andExpect(jsonPath("$.data.dishes[0].soldOut").value(true));
	}

	@Test
	void 説明と画像が無い商品はnullで返す() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		mockMvc.perform(get(BASE).session(session))
				.andExpect(jsonPath("$.data.dishes[0].description").isEmpty())
				.andExpect(jsonPath("$.data.dishes[0].imageUrl").isEmpty());
	}

	@Test
	void 一覧はカテゴリの表示順_商品の表示順_商品IDの順で論理削除を含まない() throws Exception {
		insertCategory(1, "ドリンク", 2);
		insertCategory(2, "バーガー", 1);
		insertDish(11, 1, "コーラ", 300, 1);
		insertDish(21, 2, "チーズバーガー", 880, 2);
		insertDish(22, 2, "三日月バーガー", 980, 1);
		insertDish(23, 2, "ダブルバーガー", 1280, 2);
		insertDish(24, 2, "旧バーガー", 500, 0);
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 24");

		mockMvc.perform(get(BASE).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.dishes[*].dishId").value(contains(22, 21, 23, 11)));
	}

	@Test
	void 非表示や売り切れの商品も店舗向けの一覧には含める() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(12, 1, "チーズバーガー", 880, 2);
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE WHERE id = 11");
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 12");

		mockMvc.perform(get(BASE).session(session))
				.andExpect(jsonPath("$.data.dishes[*].dishId").value(contains(11, 12)));
	}

	@Test
	void カテゴリを指定するとそのカテゴリの商品だけを返す() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "ドリンク", 2);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(21, 2, "コーラ", 300, 1);
		insertDish(22, 2, "ジンジャーエール", 300, 2);

		mockMvc.perform(get(BASE).param("categoryId", "2").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.dishes[*].dishId").value(contains(21, 22)));
	}

	@Test
	void 商品が無いカテゴリを指定すると空の配列を返す() throws Exception {
		insertCategory(1, "バーガー", 1);

		mockMvc.perform(get(BASE).param("categoryId", "1").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.dishes", hasSize(0)));
	}

	@Test
	void 存在しないカテゴリを指定するとNOT_FOUND() throws Exception {
		mockMvc.perform(get(BASE).param("categoryId", "99999").session(session))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void 論理削除したカテゴリを指定するとNOT_FOUND() throws Exception {
		insertDeletedCategory(1, "旧メニュー", 1);

		mockMvc.perform(get(BASE).param("categoryId", "1").session(session))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void カテゴリIDが数値でなければ入力エラー() throws Exception {
		mockMvc.perform(get(BASE).param("categoryId", "abc").session(session))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	// ---------------------------------------------------------------------
	// 追加（API 詳細仕様 5.18、US-20 受け入れ条件 1・2）
	// ---------------------------------------------------------------------

	@Test
	void すべての項目を指定して商品を追加できる() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), """
				{"categoryId":1,"name":"三日月バーガー","price":980,"description":"粗びきパティ",
				 "imageUrl":"/images/crescent.webp","sortOrder":5,"visible":false}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("商品を追加しました"))
				.andExpect(jsonPath("$.data.dishId").isNumber())
				.andExpect(jsonPath("$.data.categoryId").value(1))
				.andExpect(jsonPath("$.data.categoryName").value("バーガー"))
				.andExpect(jsonPath("$.data.name").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.price").value(980))
				.andExpect(jsonPath("$.data.description").value("粗びきパティ"))
				.andExpect(jsonPath("$.data.imageUrl").value("/images/crescent.webp"))
				.andExpect(jsonPath("$.data.sortOrder").value(5))
				.andExpect(jsonPath("$.data.visible").value(false))
				.andExpect(jsonPath("$.data.soldOut").value(false));

		assertThat(countDishes()).isEqualTo(1);
	}

	@Test
	void 必須項目だけで追加すると省略した項目は既定値になる() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":980}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.description").isEmpty())
				.andExpect(jsonPath("$.data.imageUrl").isEmpty())
				.andExpect(jsonPath("$.data.sortOrder").value(1))
				.andExpect(jsonPath("$.data.visible").value(true))
				.andExpect(jsonPath("$.data.soldOut").value(false));
	}

	@Test
	void 表示順を省略するとそのカテゴリの最大に1を足した値になる() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "ドリンク", 2);
		insertDish(11, 1, "三日月バーガー", 980, 4);
		insertDish(21, 2, "コーラ", 300, 10);
		insertDish(12, 1, "旧バーガー", 500, 20);
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 12");

		// 他のカテゴリと、論理削除した商品の表示順は見ない
		send(post(BASE), "{\"categoryId\":1,\"name\":\"チーズバーガー\",\"price\":880}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.sortOrder").value(5));
	}

	@Test
	void 表示順に0を指定できる() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":980,\"sortOrder\":0}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.sortOrder").value(0));
	}

	@Test
	void 売り切れを送っても無視して売り切れでない状態で追加する() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":980,\"soldOut\":true}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.soldOut").value(false));
	}

	@Test
	void 価格0円と999999円は追加できる() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"お冷\",\"price\":0}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.price").value(0));
		send(post(BASE), "{\"categoryId\":1,\"name\":\"特上\",\"price\":999999}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.price").value(999999));
	}

	@Test
	void 商品名の前後の空白は全角も含めて除く() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"　 三日月バーガー \",\"price\":980}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.name").value("三日月バーガー"));
	}

	@Test
	void 商品名は50文字まで追加できる() throws Exception {
		insertCategory(1, "バーガー", 1);
		String name = "あ".repeat(50);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"" + name + "\",\"price\":980}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.name").value(name));
	}

	@Test
	void 説明が空文字や空白だけならnullで保存する() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"A\",\"price\":980,\"description\":\"\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.description").isEmpty());
		send(post(BASE), "{\"categoryId\":1,\"name\":\"B\",\"price\":980,\"description\":\"  \"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.description").isEmpty());

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM dishes WHERE description IS NULL",
				Integer.class)).isEqualTo(2);
	}

	@Test
	void 絵文字も1文字として数え商品名は50文字まで追加できる() throws Exception {
		insertCategory(1, "バーガー", 1);
		// サロゲートペアも 1 文字（API 詳細仕様 1.2）
		String name = new String(Character.toChars(0x1F354)).repeat(50);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"" + name + "\",\"price\":980}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.name").value(name));
	}

	@Test
	void 絵文字も1文字として数え説明は500文字まで追加できる() throws Exception {
		insertCategory(1, "バーガー", 1);
		String description = new String(Character.toChars(0x1F354)).repeat(500);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"A\",\"price\":980,\"description\":\"" + description + "\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.description").value(description));
	}

	@Test
	void 説明は500文字まで追加できる() throws Exception {
		insertCategory(1, "バーガー", 1);
		String description = "あ".repeat(500);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"A\",\"price\":980,\"description\":\"" + description + "\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.description").value(description));
	}

	@Test
	void 商品名が無ければ入力エラーで保存しない() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectFieldError(send(post(BASE), "{\"categoryId\":1,\"price\":980}"), "name");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 商品名が空白だけなら入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectFieldError(send(post(BASE), "{\"categoryId\":1,\"name\":\" 　\",\"price\":980}"), "name");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 商品名が51文字なら入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectFieldError(send(post(BASE),
				"{\"categoryId\":1,\"name\":\"" + "あ".repeat(51) + "\",\"price\":980}"), "name");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 価格が無ければ入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectFieldError(send(post(BASE), "{\"categoryId\":1,\"name\":\"三日月バーガー\"}"), "price");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 価格が0未満なら入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectFieldError(send(post(BASE), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":-1}"), "price");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 価格が999999を超えると入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectFieldError(send(post(BASE), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":1000000}"),
				"price");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 価格が小数なら保存しない() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":980.5}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		assertThat(countDishes()).isZero();
	}

	@Test
	void 価格が文字列なら入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":\"abc\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		assertThat(countDishes()).isZero();
	}

	@Test
	void カテゴリが無ければ入力エラー() throws Exception {
		expectFieldError(send(post(BASE), "{\"name\":\"三日月バーガー\",\"price\":980}"), "categoryId");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 必須項目がすべて空ならすべての項目のエラーを返す() throws Exception {
		send(post(BASE), "{\"name\":\"\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[*].field").value(containsInAnyOrder("categoryId", "name", "price")));
	}

	@Test
	void 説明が501文字なら入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectFieldError(send(post(BASE),
				"{\"categoryId\":1,\"name\":\"A\",\"price\":980,\"description\":\"" + "あ".repeat(501) + "\"}"),
				"description");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 画像のパスが_images_で始まらなければ入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectFieldError(send(post(BASE),
				"{\"categoryId\":1,\"name\":\"A\",\"price\":980,\"imageUrl\":\"https://example.com/a.png\"}"),
				"imageUrl");
		expectFieldError(send(post(BASE),
				"{\"categoryId\":1,\"name\":\"A\",\"price\":980,\"imageUrl\":\"/images/\"}"), "imageUrl");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 表示順が0未満なら入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectFieldError(send(post(BASE), "{\"categoryId\":1,\"name\":\"A\",\"price\":980,\"sortOrder\":-1}"),
				"sortOrder");
		assertThat(countDishes()).isZero();
	}

	@Test
	void 存在しないカテゴリに追加するとNOT_FOUND() throws Exception {
		send(post(BASE), "{\"categoryId\":99999,\"name\":\"三日月バーガー\",\"price\":980}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.message").isNotEmpty());
		assertThat(countDishes()).isZero();
	}

	@Test
	void 論理削除したカテゴリに追加するとNOT_FOUND() throws Exception {
		insertDeletedCategory(1, "旧メニュー", 1);

		send(post(BASE), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":980}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(countDishes()).isZero();
	}

	// ---------------------------------------------------------------------
	// 更新（API 詳細仕様 5.19、US-20 受け入れ条件 2・3）
	// ---------------------------------------------------------------------

	@Test
	void 商品を更新でき表示と売り切れは変わらない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "セット", 2);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE, sold_out = TRUE WHERE id = 11");

		send(put(BASE + "/11"), """
				{"categoryId":2,"name":" 三日月セット ","price":1280,"description":"ポテト付き",
				 "imageUrl":"/images/set.webp","sortOrder":7,"visible":true,"soldOut":false}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("更新しました"))
				.andExpect(jsonPath("$.data.dishId").value(11))
				.andExpect(jsonPath("$.data.categoryId").value(2))
				.andExpect(jsonPath("$.data.categoryName").value("セット"))
				.andExpect(jsonPath("$.data.name").value("三日月セット"))
				.andExpect(jsonPath("$.data.price").value(1280))
				.andExpect(jsonPath("$.data.description").value("ポテト付き"))
				.andExpect(jsonPath("$.data.imageUrl").value("/images/set.webp"))
				.andExpect(jsonPath("$.data.sortOrder").value(7))
				.andExpect(jsonPath("$.data.visible").value(false))
				.andExpect(jsonPath("$.data.soldOut").value(true));

		assertThat(dishBoolean(11, "visible")).isFalse();
		assertThat(dishBoolean(11, "sold_out")).isTrue();
	}

	@Test
	void 画像と説明をnullにすると外れる() throws Exception {
		insertCategory(1, "バーガー", 1);
		jdbcTemplate.update("""
				INSERT INTO dishes (id, category_id, name, price, description, image_url, sort_order)
				VALUES (11, 1, '三日月バーガー', 980, '粗びきパティ', '/images/crescent.webp', 1)
				""");

		send(put(BASE + "/11"),
				"{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":980,\"description\":null,\"imageUrl\":null,\"sortOrder\":1}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.description").isEmpty())
				.andExpect(jsonPath("$.data.imageUrl").isEmpty());

		assertThat(jdbcTemplate.queryForObject("SELECT image_url FROM dishes WHERE id = 11", String.class)).isNull();
	}

	@Test
	void 更新で表示順を省略すると入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 3);

		expectFieldError(send(put(BASE + "/11"), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":980}"),
				"sortOrder");
		assertThat(dishPrice(11)).isEqualTo(980);
	}

	@Test
	void 更新で価格を0未満にすると入力エラーで変わらない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		expectFieldError(send(put(BASE + "/11"),
				"{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":-100,\"sortOrder\":1}"), "price");
		assertThat(dishPrice(11)).isEqualTo(980);
	}

	@Test
	void 更新で商品名を空にすると入力エラーで変わらない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		expectFieldError(send(put(BASE + "/11"), "{\"categoryId\":1,\"name\":\"\",\"price\":980,\"sortOrder\":1}"),
				"name");
		assertThat(jdbcTemplate.queryForObject("SELECT name FROM dishes WHERE id = 11", String.class))
				.isEqualTo("三日月バーガー");
	}

	@Test
	void 更新でカテゴリを空にすると入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		expectFieldError(send(put(BASE + "/11"), "{\"name\":\"三日月バーガー\",\"price\":980,\"sortOrder\":1}"),
				"categoryId");
	}

	@Test
	void 存在しない商品の更新はNOT_FOUND() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(put(BASE + "/99999"), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":980,\"sortOrder\":1}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void 論理削除した商品の更新はNOT_FOUND() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 11");

		send(put(BASE + "/11"), "{\"categoryId\":1,\"name\":\"新バーガー\",\"price\":500,\"sortOrder\":1}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(dishPrice(11)).isEqualTo(980);
	}

	@Test
	void 存在しないカテゴリへ移すとNOT_FOUNDで変わらない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDeletedCategory(2, "旧メニュー", 2);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		send(put(BASE + "/11"), "{\"categoryId\":2,\"name\":\"三日月バーガー\",\"price\":980,\"sortOrder\":1}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(jdbcTemplate.queryForObject("SELECT category_id FROM dishes WHERE id = 11", Long.class))
				.isEqualTo(1L);
	}

	@Test
	void 価格を変更しても確定済みの注文の金額は変わらない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertOpenSessionWithOrder(30, 11, "三日月バーガー", 980, 2);

		send(put(BASE + "/11"), "{\"categoryId\":1,\"name\":\"三日月バーガー\",\"price\":1080,\"sortOrder\":1}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.price").value(1080));

		assertThat(dishPrice(11)).isEqualTo(1080);
		assertThat(jdbcTemplate.queryForObject("SELECT unit_price FROM order_items WHERE id = 1", Integer.class))
				.isEqualTo(980);
		mockMvc.perform(get("/api/admin/sessions/30").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items[0].unitPrice").value(980))
				.andExpect(jsonPath("$.data.totalAmount").value(1960));
	}

	@Test
	void 商品名を変更しても確定済みの注文の商品名は変わらない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertOpenSessionWithOrder(30, 11, "三日月バーガー", 980, 1);

		send(put(BASE + "/11"), "{\"categoryId\":1,\"name\":\"新三日月バーガー\",\"price\":980,\"sortOrder\":1}")
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/admin/sessions/30").session(session))
				.andExpect(jsonPath("$.data.orders[0].items[0].dishName").value("三日月バーガー"));
	}

	// ---------------------------------------------------------------------
	// 削除（API 詳細仕様 5.20、US-20 受け入れ条件 5）
	// ---------------------------------------------------------------------

	@Test
	void 商品を論理削除すると一覧から消える() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(12, 1, "チーズバーガー", 880, 2);

		send(delete(BASE + "/11"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("削除しました"))
				.andExpect(jsonPath("$.data").doesNotExist());

		assertThat(dishBoolean(11, "deleted")).isTrue();
		mockMvc.perform(get(BASE).session(session))
				.andExpect(jsonPath("$.data.dishes[*].dishId").value(contains(12)));
	}

	@Test
	void 削除した商品はカテゴリの商品数から外れカテゴリを削除できるようになる() throws Exception {
		insertCategory(1, "季節限定", 1);
		insertDish(11, 1, "月見バーガー", 980, 1);

		send(delete("/api/admin/categories/1")).andExpect(status().isConflict());
		send(delete(BASE + "/11")).andExpect(status().isOk());

		mockMvc.perform(get("/api/admin/categories").session(session))
				.andExpect(jsonPath("$.data.categories[0].dishCount").value(0));
		send(delete("/api/admin/categories/1")).andExpect(status().isOk());
	}

	@Test
	void 削除しても過去の注文明細には商品名が残る() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertOpenSessionWithOrder(30, 11, "三日月バーガー", 980, 2);

		send(delete(BASE + "/11")).andExpect(status().isOk());

		mockMvc.perform(get("/api/admin/sessions/30").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orders[0].items[0].dishName").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.orders[0].items[0].unitPrice").value(980))
				.andExpect(jsonPath("$.data.totalAmount").value(1960));
	}

	@Test
	void 存在しない商品の削除はNOT_FOUND() throws Exception {
		send(delete(BASE + "/99999"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void 削除済みの商品をもう一度削除するとNOT_FOUND() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		send(delete(BASE + "/11")).andExpect(status().isOk());

		send(delete(BASE + "/11"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	// ---------------------------------------------------------------------
	// 表示／非表示（API 詳細仕様 5.21、US-20 受け入れ条件 4）
	// ---------------------------------------------------------------------

	@Test
	void 非表示に切り替えてまた表示に戻せる() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		send(patch(BASE + "/11/visibility"), "{\"visible\":false}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("表示設定を更新しました"))
				.andExpect(jsonPath("$.data.dishId").value(11))
				.andExpect(jsonPath("$.data.visible").value(false));
		assertThat(dishBoolean(11, "visible")).isFalse();

		send(patch(BASE + "/11/visibility"), "{\"visible\":true}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.visible").value(true));
		assertThat(dishBoolean(11, "visible")).isTrue();
	}

	@Test
	void 同じ値に切り替えても成功する() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		send(patch(BASE + "/11/visibility"), "{\"visible\":true}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.visible").value(true));
	}

	@Test
	void 表示の切り替えは売り切れに影響しない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");

		send(patch(BASE + "/11/visibility"), "{\"visible\":false}").andExpect(status().isOk());

		assertThat(dishBoolean(11, "sold_out")).isTrue();
	}

	@Test
	void 表示の指定が無ければ入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		expectFieldError(send(patch(BASE + "/11/visibility"), "{}"), "visible");
		send(patch(BASE + "/11/visibility"), "{\"visible\":\"abc\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		assertThat(dishBoolean(11, "visible")).isTrue();
	}

	@Test
	void 存在しない商品や削除済みの商品の表示は切り替えられない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 11");

		send(patch(BASE + "/99999/visibility"), "{\"visible\":false}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		send(patch(BASE + "/11/visibility"), "{\"visible\":false}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(dishBoolean(11, "visible")).isTrue();
	}

	// ---------------------------------------------------------------------
	// 売り切れ（API 詳細仕様 5.22、US-21）
	// ---------------------------------------------------------------------

	@Test
	void 売り切れに切り替えてまた注文できる状態に戻せる() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		send(patch(BASE + "/11/sold-out"), "{\"soldOut\":true}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("売り切れ設定を更新しました"))
				.andExpect(jsonPath("$.data.dishId").value(11))
				.andExpect(jsonPath("$.data.soldOut").value(true));
		assertThat(dishBoolean(11, "sold_out")).isTrue();

		send(patch(BASE + "/11/sold-out"), "{\"soldOut\":false}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.soldOut").value(false));
		assertThat(dishBoolean(11, "sold_out")).isFalse();
	}

	@Test
	void 売り切れの切り替えは表示に影響しない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE WHERE id = 11");

		send(patch(BASE + "/11/sold-out"), "{\"soldOut\":true}").andExpect(status().isOk());

		assertThat(dishBoolean(11, "visible")).isFalse();
	}

	@Test
	void 売り切れの指定が無ければ入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		expectFieldError(send(patch(BASE + "/11/sold-out"), "{}"), "soldOut");
		assertThat(dishBoolean(11, "sold_out")).isFalse();
	}

	@Test
	void 存在しない商品や削除済みの商品の売り切れは切り替えられない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 11");

		send(patch(BASE + "/99999/sold-out"), "{\"soldOut\":true}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		send(patch(BASE + "/11/sold-out"), "{\"soldOut\":true}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(dishBoolean(11, "sold_out")).isFalse();
	}

	@Test
	void 商品IDが数値でなければ入力エラー() throws Exception {
		send(patch(BASE + "/abc/sold-out"), "{\"soldOut\":true}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	// ---------------------------------------------------------------------
	// 同時実行（技術設計書 5.5、US-19 受け入れ条件 3）
	// ---------------------------------------------------------------------

	@Test
	void カテゴリの削除と商品の追加が同時でも削除したカテゴリに商品が残らない() throws Exception {
		for (int i = 0; i < 20; i++) {
			jdbcTemplate.update("DELETE FROM dishes");
			jdbcTemplate.update("DELETE FROM categories");
			insertCategory(1, "季節限定", 1);

			List<Object> results = runConcurrently(List.of(
					() -> {
						adminCategoryService.deleteCategory(1);
						return "deleted";
					},
					() -> adminDishService.addDish(
							new AddDishRequest(1L, "月見バーガー", 980, null, null, null, null))));

			assertNoDishInDeletedCategory(1);
			// どちらか一方だけが成功する
			boolean categoryDeleted = results.get(0).equals("deleted");
			boolean dishAdded = results.get(1) instanceof DishResponse;
			assertThat(categoryDeleted ^ dishAdded).as("試行 %d: %s", i, results).isTrue();
			if (!categoryDeleted) {
				assertThat(errorCodeOf(results.get(0))).isEqualTo(ErrorCode.CATEGORY_HAS_DISHES);
			}
			if (!dishAdded) {
				assertThat(errorCodeOf(results.get(1))).isEqualTo(ErrorCode.NOT_FOUND);
			}
		}
	}

	@Test
	void カテゴリの削除と商品の移動が同時でも削除したカテゴリに商品が残らない() throws Exception {
		for (int i = 0; i < 20; i++) {
			jdbcTemplate.update("DELETE FROM dishes");
			jdbcTemplate.update("DELETE FROM categories");
			insertCategory(1, "バーガー", 1);
			insertCategory(2, "季節限定", 2);
			insertDish(11, 1, "月見バーガー", 980, 1);

			List<Object> results = runConcurrently(List.of(
					() -> {
						adminCategoryService.deleteCategory(2);
						return "deleted";
					},
					() -> adminDishService.updateDish(11,
							new UpdateDishRequest(2L, "月見バーガー", 980, null, null, 1))));

			assertNoDishInDeletedCategory(2);
			boolean categoryDeleted = results.get(0).equals("deleted");
			boolean dishMoved = results.get(1) instanceof DishResponse;
			assertThat(categoryDeleted ^ dishMoved).as("試行 %d: %s", i, results).isTrue();
		}
	}

	// ---------------------------------------------------------------------
	// ヘルパー
	// ---------------------------------------------------------------------

	private void expectFieldError(ResultActions actions, String field) throws Exception {
		actions.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.message").value("入力内容を確認してください"))
				.andExpect(jsonPath("$.data.fields[*].field").value(contains(field)))
				.andExpect(jsonPath("$.data.fields[0].message").isNotEmpty());
	}

	private void assertNoDishInDeletedCategory(long categoryId) {
		Integer count = jdbcTemplate.queryForObject("""
				SELECT COUNT(*)
				FROM dishes d
				JOIN categories c ON c.id = d.category_id
				WHERE c.id = ? AND c.deleted = TRUE AND d.deleted = FALSE
				""", Integer.class, categoryId);
		assertThat(count).isZero();
	}

	private static ErrorCode errorCodeOf(Object result) {
		assertThat(result).isInstanceOf(BusinessException.class);
		return ((BusinessException) result).getErrorCode();
	}

	/** タスクを同時に始め、戻り値または投げられた例外を順に返す */
	private List<Object> runConcurrently(List<? extends Callable<?>> tasks) throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
		CountDownLatch ready = new CountDownLatch(tasks.size());
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<Object>> futures = new ArrayList<>();
			for (Callable<?> task : tasks) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					start.await();
					try {
						return task.call();
					} catch (Exception e) {
						return e;
					}
				}));
			}
			ready.await(10, TimeUnit.SECONDS);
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

	/** テーブル A-1 の利用中のセッションに、指定した商品の注文明細を 1 件入れる */
	private void insertOpenSessionWithOrder(long sessionId, long dishId, String dishName, int unitPrice,
			int quantity) {
		jdbcTemplate.update(
				"INSERT INTO dining_tables (id, name, table_token) VALUES (1, 'A-1', 'token00000000000000001')");
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, started_at)
				VALUES (?, ?, 1, 2, 'OPEN', '2026-11-28 11:00:00')
				""", sessionId, String.format("session%015d", sessionId));
		jdbcTemplate.update("INSERT INTO orders (id, session_id, ordered_at) VALUES (1, ?, '2026-11-28 11:10:00')",
				sessionId);
		jdbcTemplate.update("""
				INSERT INTO order_items (id, order_id, dish_id, dish_name, unit_price, quantity)
				VALUES (1, 1, ?, ?, ?, ?)
				""", dishId, dishName, unitPrice, quantity);
	}

	private void insertCategory(long id, String name, int sortOrder) {
		jdbcTemplate.update("INSERT INTO categories (id, name, sort_order) VALUES (?, ?, ?)", id, name, sortOrder);
	}

	private void insertDeletedCategory(long id, String name, int sortOrder) {
		jdbcTemplate.update("INSERT INTO categories (id, name, sort_order, deleted) VALUES (?, ?, ?, TRUE)", id, name,
				sortOrder);
	}

	private void insertDish(long id, long categoryId, String name, int price, int sortOrder) {
		jdbcTemplate.update("INSERT INTO dishes (id, category_id, name, price, sort_order) VALUES (?, ?, ?, ?, ?)",
				id, categoryId, name, price, sortOrder);
	}

	private int countDishes() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM dishes", Integer.class);
	}

	private int dishPrice(long dishId) {
		return jdbcTemplate.queryForObject("SELECT price FROM dishes WHERE id = ?", Integer.class, dishId);
	}

	private boolean dishBoolean(long dishId, String column) {
		return jdbcTemplate.queryForObject("SELECT " + column + " FROM dishes WHERE id = ?", Boolean.class, dishId);
	}

	/** ログイン済みで CSRF トークンを付けて送る */
	private ResultActions send(MockHttpServletRequestBuilder builder) throws Exception {
		return mockMvc.perform(builder.session(session)
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue()));
	}

	private ResultActions send(MockHttpServletRequestBuilder builder, String json) throws Exception {
		return send(builder.contentType(MediaType.APPLICATION_JSON).content(json));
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
