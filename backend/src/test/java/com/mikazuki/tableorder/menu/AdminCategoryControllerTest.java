package com.mikazuki.tableorder.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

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

import jakarta.servlet.http.Cookie;

/**
 * メニュー管理画面（SC-S-05）のカテゴリ管理 API（F-S-09、US-19、API 詳細仕様 5.12〜5.16）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminCategoryControllerTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";
	private static final String CSRF_COOKIE = "XSRF-TOKEN";
	private static final String CSRF_HEADER = "X-XSRF-TOKEN";
	private static final String BASE = "/api/admin/categories";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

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
	void 未ログインではカテゴリ一覧を取得できない() throws Exception {
		mockMvc.perform(get(BASE))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void CSRFトークンが無いとカテゴリを追加できない() throws Exception {
		mockMvc.perform(post(BASE).session(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"バーガー\"}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(countCategories()).isZero();
	}

	@Test
	void CSRFトークンが無いとカテゴリを削除できない() throws Exception {
		insertCategory(1, "バーガー", 1);

		mockMvc.perform(delete(BASE + "/1").session(session))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(isDeleted(1)).isFalse();
	}

	// ---------------------------------------------------------------------
	// 一覧（API 詳細仕様 5.12）
	// ---------------------------------------------------------------------

	@Test
	void カテゴリが無いときは空の配列を返す() throws Exception {
		mockMvc.perform(get(BASE).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.categories", hasSize(0)));
	}

	@Test
	void 一覧は表示順の昇順で論理削除を含まない() throws Exception {
		insertCategory(1, "ドリンク", 3);
		insertCategory(2, "バーガー", 1);
		insertCategory(3, "サイド", 2);
		insertDeletedCategory(4, "旧メニュー", 0);

		mockMvc.perform(get(BASE).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories", hasSize(3)))
				.andExpect(jsonPath("$.data.categories[*].categoryId").value(contains(2, 3, 1)))
				.andExpect(jsonPath("$.data.categories[*].name").value(contains("バーガー", "サイド", "ドリンク")))
				.andExpect(jsonPath("$.data.categories[*].sortOrder").value(contains(1, 2, 3)));
	}

	@Test
	void 商品数は論理削除されていない商品だけを数える() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "ドリンク", 2);
		insertDish(11, 1, "三日月バーガー", false);
		insertDish(12, 1, "チーズバーガー", false);
		insertDish(13, 1, "旧バーガー", true);
		insertDish(21, 2, "旧コーラ", true);

		mockMvc.perform(get(BASE).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishCount").value(2))
				.andExpect(jsonPath("$.data.categories[1].dishCount").value(0));
	}

	@Test
	void 非表示や売り切れの商品も商品数に含める() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", false);
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE, sold_out = TRUE WHERE id = 11");

		mockMvc.perform(get(BASE).session(session))
				.andExpect(jsonPath("$.data.categories[0].dishCount").value(1));
	}

	// ---------------------------------------------------------------------
	// 追加（API 詳細仕様 5.13、US-19 受け入れ条件 1）
	// ---------------------------------------------------------------------

	@Test
	void 最初のカテゴリは表示順1で追加される() throws Exception {
		send(post(BASE), "{\"name\":\"バーガー\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("カテゴリを追加しました"))
				.andExpect(jsonPath("$.data.categoryId").isNumber())
				.andExpect(jsonPath("$.data.name").value("バーガー"))
				.andExpect(jsonPath("$.data.sortOrder").value(1))
				.andExpect(jsonPath("$.data.dishCount").value(0));

		assertThat(countCategories()).isEqualTo(1);
	}

	@Test
	void 追加したカテゴリの表示順は既存の最大に1を足した値になる() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "ドリンク", 5);

		send(post(BASE), "{\"name\":\"デザート\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.sortOrder").value(6));
	}

	@Test
	void 追加したカテゴリは一覧の末尾に出る() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(post(BASE), "{\"name\":\"ドリンク\"}").andExpect(status().isCreated());

		mockMvc.perform(get(BASE).session(session))
				.andExpect(jsonPath("$.data.categories[*].name").value(contains("バーガー", "ドリンク")));
	}

	@Test
	void カテゴリ名の前後の空白は全角も含めて除く() throws Exception {
		send(post(BASE), "{\"name\":\"　 バーガー 　\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.name").value("バーガー"));

		assertThat(jdbcTemplate.queryForObject("SELECT name FROM categories", String.class)).isEqualTo("バーガー");
	}

	@Test
	void カテゴリ名は30文字まで追加できる() throws Exception {
		String name = "あ".repeat(30);

		send(post(BASE), "{\"name\":\"" + name + "\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.name").value(name));
	}

	@Test
	void 絵文字も1文字として数えカテゴリ名は30文字まで追加できる() throws Exception {
		// サロゲートペアも 1 文字（API 詳細仕様 1.2）
		String name = new String(Character.toChars(0x1F354)).repeat(30);

		send(post(BASE), "{\"name\":\"" + name + "\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.name").value(name));
	}

	@Test
	void 前後の空白を除いて30文字なら追加できる() throws Exception {
		String name = "あ".repeat(30);

		send(post(BASE), "{\"name\":\"  " + name + "  \"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.name").value(name));
	}

	@Test
	void カテゴリ名が31文字なら入力エラー() throws Exception {
		expectNameError(send(post(BASE), "{\"name\":\"" + "あ".repeat(31) + "\"}"));
		assertThat(countCategories()).isZero();
	}

	@Test
	void カテゴリ名が空なら入力エラー() throws Exception {
		expectNameError(send(post(BASE), "{\"name\":\"\"}"));
		assertThat(countCategories()).isZero();
	}

	@Test
	void カテゴリ名が空白だけなら入力エラー() throws Exception {
		expectNameError(send(post(BASE), "{\"name\":\" 　 \"}"));
		assertThat(countCategories()).isZero();
	}

	@Test
	void カテゴリ名が無ければ入力エラー() throws Exception {
		expectNameError(send(post(BASE), "{}"));
		assertThat(countCategories()).isZero();
	}

	@Test
	void JSONとして読めない本文は入力エラー() throws Exception {
		send(post(BASE), "{\"name\":")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields", hasSize(1)));
		assertThat(countCategories()).isZero();
	}

	// ---------------------------------------------------------------------
	// 更新（API 詳細仕様 5.14、US-19 受け入れ条件 1）
	// ---------------------------------------------------------------------

	@Test
	void カテゴリ名を変更でき表示順は変わらない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "ドリンク", 2);
		insertDish(21, 2, "コーラ", false);

		send(put(BASE + "/2"), "{\"name\":\" ソフトドリンク \"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("更新しました"))
				.andExpect(jsonPath("$.data.categoryId").value(2))
				.andExpect(jsonPath("$.data.name").value("ソフトドリンク"))
				.andExpect(jsonPath("$.data.sortOrder").value(2))
				.andExpect(jsonPath("$.data.dishCount").value(1));

		assertThat(jdbcTemplate.queryForObject("SELECT name FROM categories WHERE id = 2", String.class))
				.isEqualTo("ソフトドリンク");
		assertThat(jdbcTemplate.queryForObject("SELECT name FROM categories WHERE id = 1", String.class))
				.isEqualTo("バーガー");
	}

	@Test
	void 同じ名前で更新しても成功する() throws Exception {
		insertCategory(1, "バーガー", 1);

		send(put(BASE + "/1"), "{\"name\":\"バーガー\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.name").value("バーガー"));
	}

	@Test
	void 存在しないカテゴリの更新はNOT_FOUND() throws Exception {
		send(put(BASE + "/99999"), "{\"name\":\"バーガー\"}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.data").doesNotExist());
	}

	@Test
	void 論理削除したカテゴリの更新はNOT_FOUND() throws Exception {
		insertDeletedCategory(1, "旧メニュー", 1);

		send(put(BASE + "/1"), "{\"name\":\"新メニュー\"}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));

		assertThat(jdbcTemplate.queryForObject("SELECT name FROM categories WHERE id = 1", String.class))
				.isEqualTo("旧メニュー");
	}

	@Test
	void 更新でカテゴリ名を空白にすると入力エラーで変わらない() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectNameError(send(put(BASE + "/1"), "{\"name\":\"  \"}"));

		assertThat(jdbcTemplate.queryForObject("SELECT name FROM categories WHERE id = 1", String.class))
				.isEqualTo("バーガー");
	}

	@Test
	void 更新でカテゴリ名が31文字なら入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);

		expectNameError(send(put(BASE + "/1"), "{\"name\":\"" + "a".repeat(31) + "\"}"));
	}

	@Test
	void カテゴリIDが数値でなければ入力エラー() throws Exception {
		send(put(BASE + "/abc"), "{\"name\":\"バーガー\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	// ---------------------------------------------------------------------
	// 削除（API 詳細仕様 5.15、US-19 受け入れ条件 3）
	// ---------------------------------------------------------------------

	@Test
	void 商品が無いカテゴリは論理削除される() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "季節限定", 2);

		send(delete(BASE + "/2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("削除しました"))
				.andExpect(jsonPath("$.data").doesNotExist());

		// 行は残り、論理削除フラグが立つ
		assertThat(isDeleted(2)).isTrue();
		mockMvc.perform(get(BASE).session(session))
				.andExpect(jsonPath("$.data.categories[*].categoryId").value(contains(1)));
	}

	@Test
	void 商品が紐づくカテゴリは削除できず理由を返す() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", false);
		insertDish(12, 1, "チーズバーガー", false);

		send(delete(BASE + "/1"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CATEGORY_HAS_DISHES"))
				.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("2 件")))
				.andExpect(jsonPath("$.data").doesNotExist());

		assertThat(isDeleted(1)).isFalse();
	}

	@Test
	void 非表示の商品だけが紐づくカテゴリも削除できない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", false);
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE WHERE id = 11");

		send(delete(BASE + "/1"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CATEGORY_HAS_DISHES"));

		assertThat(isDeleted(1)).isFalse();
	}

	@Test
	void 論理削除した商品だけが残るカテゴリは削除できる() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "旧バーガー", true);

		send(delete(BASE + "/1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"));

		assertThat(isDeleted(1)).isTrue();
	}

	@Test
	void 存在しないカテゴリの削除はNOT_FOUND() throws Exception {
		send(delete(BASE + "/99999"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void 削除済みのカテゴリをもう一度削除するとNOT_FOUND() throws Exception {
		insertDeletedCategory(1, "旧メニュー", 1);

		send(delete(BASE + "/1"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void 削除したあとに追加したカテゴリの表示順は残っているカテゴリの最大に1を足した値になる() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "季節限定", 2);
		send(delete(BASE + "/2")).andExpect(status().isOk());

		send(post(BASE), "{\"name\":\"ドリンク\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.sortOrder").value(2));
	}

	// ---------------------------------------------------------------------
	// 表示順の一括更新（API 詳細仕様 5.16、US-19 受け入れ条件 2）
	// ---------------------------------------------------------------------

	@Test
	void 指定した順に表示順を1から振り直す() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "サイド", 2);
		insertCategory(3, "ドリンク", 3);

		send(put(BASE + "/sort-order"), "{\"categoryIds\":[3,1,2]}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("表示順を更新しました"))
				.andExpect(jsonPath("$.data.categories[*].categoryId").value(contains(3, 1, 2)))
				.andExpect(jsonPath("$.data.categories[*].sortOrder").value(contains(1, 2, 3)));

		assertThat(sortOrders()).containsExactly(2, 3, 1);
		mockMvc.perform(get(BASE).session(session))
				.andExpect(jsonPath("$.data.categories[*].categoryId").value(contains(3, 1, 2)));
	}

	@Test
	void 表示順が飛び飛びでも1から振り直す() throws Exception {
		insertCategory(1, "バーガー", 10);
		insertCategory(2, "サイド", 20);

		send(put(BASE + "/sort-order"), "{\"categoryIds\":[1,2]}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[*].sortOrder").value(contains(1, 2)));

		assertThat(sortOrders()).containsExactly(1, 2);
	}

	@Test
	void 並べ替えの結果にも商品数を含める() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "ドリンク", 2);
		insertDish(11, 1, "三日月バーガー", false);

		send(put(BASE + "/sort-order"), "{\"categoryIds\":[2,1]}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[*].dishCount").value(contains(0, 1)));
	}

	@Test
	void 論理削除したカテゴリは並べ替えの対象に含めない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "ドリンク", 2);
		insertDeletedCategory(3, "旧メニュー", 3);

		send(put(BASE + "/sort-order"), "{\"categoryIds\":[2,1]}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[*].categoryId").value(contains(2, 1)));
	}

	@Test
	void 一部のカテゴリが足りなければ入力エラーで表示順は変わらない() throws Exception {
		insertThreeCategories();

		expectSortOrderError(send(put(BASE + "/sort-order"), "{\"categoryIds\":[3,1]}"));
		assertThat(sortOrders()).containsExactly(1, 2, 3);
	}

	@Test
	void 同じカテゴリを2回含むと入力エラーで表示順は変わらない() throws Exception {
		insertThreeCategories();

		expectSortOrderError(send(put(BASE + "/sort-order"), "{\"categoryIds\":[3,1,2,1]}"));
		assertThat(sortOrders()).containsExactly(1, 2, 3);
	}

	@Test
	void 件数が同じでも重複があれば入力エラー() throws Exception {
		insertThreeCategories();

		expectSortOrderError(send(put(BASE + "/sort-order"), "{\"categoryIds\":[3,1,1]}"));
		assertThat(sortOrders()).containsExactly(1, 2, 3);
	}

	@Test
	void 存在しないカテゴリを含むと入力エラーで表示順は変わらない() throws Exception {
		insertThreeCategories();

		expectSortOrderError(send(put(BASE + "/sort-order"), "{\"categoryIds\":[3,1,2,99999]}"));
		assertThat(sortOrders()).containsExactly(1, 2, 3);
	}

	@Test
	void 論理削除したカテゴリを含むと入力エラー() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "ドリンク", 2);
		insertDeletedCategory(3, "旧メニュー", 3);

		expectSortOrderError(send(put(BASE + "/sort-order"), "{\"categoryIds\":[3,2,1]}"));
		assertThat(sortOrders()).containsExactly(1, 2, 3);
	}

	@Test
	void nullを含むと入力エラー() throws Exception {
		insertThreeCategories();

		send(put(BASE + "/sort-order"), "{\"categoryIds\":[3,null,2]}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		assertThat(sortOrders()).containsExactly(1, 2, 3);
	}

	@Test
	void 並び順が無ければ入力エラー() throws Exception {
		insertThreeCategories();

		send(put(BASE + "/sort-order"), "{}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("categoryIds"));
		assertThat(sortOrders()).containsExactly(1, 2, 3);
	}

	@Test
	void カテゴリがあるのに空の配列なら入力エラー() throws Exception {
		insertThreeCategories();

		expectSortOrderError(send(put(BASE + "/sort-order"), "{\"categoryIds\":[]}"));
		assertThat(sortOrders()).containsExactly(1, 2, 3);
	}

	@Test
	void カテゴリが無いときは空の配列で更新できる() throws Exception {
		send(put(BASE + "/sort-order"), "{\"categoryIds\":[]}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories", hasSize(0)));
	}

	@Test
	void CSRFトークンが無いと表示順を更新できない() throws Exception {
		insertThreeCategories();

		mockMvc.perform(put(BASE + "/sort-order").session(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryIds\":[3,2,1]}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		assertThat(sortOrders()).containsExactly(1, 2, 3);
	}

	// ---------------------------------------------------------------------
	// ヘルパー
	// ---------------------------------------------------------------------

	private void expectNameError(ResultActions actions) throws Exception {
		actions.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.message").value("入力内容を確認してください"))
				.andExpect(jsonPath("$.data.fields", hasSize(1)))
				.andExpect(jsonPath("$.data.fields[0].field").value("name"))
				.andExpect(jsonPath("$.data.fields[0].message").isNotEmpty());
	}

	private void expectSortOrderError(ResultActions actions) throws Exception {
		actions.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("categoryIds"))
				.andExpect(jsonPath("$.data.fields[0].message").isNotEmpty());
	}

	private void insertThreeCategories() {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "サイド", 2);
		insertCategory(3, "ドリンク", 3);
	}

	private void insertCategory(long id, String name, int sortOrder) {
		jdbcTemplate.update("INSERT INTO categories (id, name, sort_order) VALUES (?, ?, ?)", id, name, sortOrder);
	}

	private void insertDeletedCategory(long id, String name, int sortOrder) {
		jdbcTemplate.update("INSERT INTO categories (id, name, sort_order, deleted) VALUES (?, ?, ?, TRUE)", id, name,
				sortOrder);
	}

	private void insertDish(long id, long categoryId, String name, boolean deleted) {
		jdbcTemplate.update(
				"INSERT INTO dishes (id, category_id, name, price, sort_order, deleted) VALUES (?, ?, ?, 500, 1, ?)",
				id, categoryId, name, deleted);
	}

	private int countCategories() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM categories", Integer.class);
	}

	private boolean isDeleted(long categoryId) {
		return jdbcTemplate.queryForObject("SELECT deleted FROM categories WHERE id = ?", Boolean.class, categoryId);
	}

	/** ID の昇順に並べた表示順 */
	private List<Integer> sortOrders() {
		return jdbcTemplate.queryForList("SELECT sort_order FROM categories ORDER BY id", Integer.class);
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
