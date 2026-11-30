package com.mikazuki.tableorder.menu;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.mikazuki.tableorder.TestcontainersConfiguration;

/**
 * メニュー画面（SC-C-02）のメニュー取得 API（F-C-03、US-03、API 詳細仕様 2.2・4.4）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CustomerMenuControllerTest {

	private static final String MENU = "/api/customer/menu";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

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
	}

	// ---------------------------------------------------------------------
	// 認証（API 詳細仕様 1.1：メニュー取得は認証不要）
	// ---------------------------------------------------------------------

	@Test
	void ログインもセッショントークンも無しで取得できる() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.categories", hasSize(1)));
	}

	@Test
	void 誤ったセッショントークンを付けても取得できる() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		mockMvc.perform(get(MENU).header("X-Session-Token", "invalid-token"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"));
	}

	// ---------------------------------------------------------------------
	// 項目（API 詳細仕様 2.2、4.4）
	// ---------------------------------------------------------------------

	@Test
	void カテゴリと商品の項目をすべて返す() throws Exception {
		insertCategory(1, "バーガー", 1);
		jdbcTemplate.update("""
				INSERT INTO dishes (id, category_id, name, price, description, image_url, sort_order, sold_out)
				VALUES (11, 1, '三日月バーガー', 980, '粗びきパティにチェダーチーズと三日月ソース。',
				        '/images/crescent-burger.webp', 3, FALSE)
				""");

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").isString())
				.andExpect(jsonPath("$.data.categories[0].categoryId").value(1))
				.andExpect(jsonPath("$.data.categories[0].name").value("バーガー"))
				.andExpect(jsonPath("$.data.categories[0].sortOrder").value(1))
				.andExpect(jsonPath("$.data.categories[0].dishes", hasSize(1)))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].dishId").value(11))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].name").value("三日月バーガー"))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].price").value(980))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].description")
						.value("粗びきパティにチェダーチーズと三日月ソース。"))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].imageUrl").value("/images/crescent-burger.webp"))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].soldOut").value(false))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].sortOrder").value(3));
	}

	@Test
	void 説明と画像が無い商品はnullで返す() throws Exception {
		insertCategory(1, "サイド", 1);
		insertDish(21, 1, "ポテト", 350, 1);

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishes[0].description").value(nullValue()))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].imageUrl").value(nullValue()));
	}

	@Test
	void 店舗用の項目は返さない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishes[0]", not(hasKey("visible"))))
				.andExpect(jsonPath("$.data.categories[0].dishes[0]", not(hasKey("deleted"))))
				.andExpect(jsonPath("$.data.categories[0].dishes[0]", not(hasKey("categoryId"))))
				.andExpect(jsonPath("$.data.categories[0]", not(hasKey("deleted"))));
	}

	// ---------------------------------------------------------------------
	// 並び順（US-03 受け入れ条件 1、API 詳細仕様 4.4）
	// ---------------------------------------------------------------------

	@Test
	void カテゴリは店舗側で設定した表示順に並ぶ() throws Exception {
		insertCategory(1, "ドリンク", 3);
		insertCategory(2, "バーガー", 1);
		insertCategory(3, "サイド", 2);
		insertDish(11, 1, "コーラ", 300, 1);
		insertDish(12, 2, "三日月バーガー", 980, 1);
		insertDish(13, 3, "ポテト", 350, 1);

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[*].name", contains("バーガー", "サイド", "ドリンク")))
				.andExpect(jsonPath("$.data.categories[*].sortOrder", contains(1, 2, 3)));
	}

	@Test
	void 商品は表示順_同じならIDの順に並ぶ() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(14, 1, "D", 100, 2);
		insertDish(13, 1, "C", 100, 1);
		insertDish(12, 1, "B", 100, 2);
		insertDish(11, 1, "A", 100, 0);

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishes[*].dishId", contains(11, 13, 12, 14)));
	}

	@Test
	void 商品は自分のカテゴリにだけ入る() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "サイド", 2);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(21, 2, "ポテト", 350, 1);
		insertDish(12, 1, "チーズバーガー", 880, 2);

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishes[*].dishId", contains(11, 12)))
				.andExpect(jsonPath("$.data.categories[1].dishes[*].dishId", contains(21)));
	}

	// ---------------------------------------------------------------------
	// 売り切れ・非表示・削除（US-03 受け入れ条件 3、4）
	// ---------------------------------------------------------------------

	@Test
	void 売り切れの商品は売り切れとして返す() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(12, 1, "チーズバーガー", 880, 2);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 12");

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishes[*].dishId", contains(11, 12)))
				.andExpect(jsonPath("$.data.categories[0].dishes[*].soldOut", contains(false, true)));
	}

	@Test
	void 非表示の商品は返さない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(12, 1, "チーズバーガー", 880, 2);
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE WHERE id = 12");

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishes[*].dishId", contains(11)));
	}

	@Test
	void 論理削除した商品は返さない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(12, 1, "チーズバーガー", 880, 2);
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 12");

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishes[*].dishId", contains(11)));
	}

	@Test
	void 非表示かつ売り切れの商品は返さない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(12, 1, "チーズバーガー", 880, 2);
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE, sold_out = TRUE WHERE id = 12");

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishes[*].dishId", contains(11)));
	}

	// ---------------------------------------------------------------------
	// カテゴリの除外（API 詳細仕様 4.4：表示できる商品が無いカテゴリは含めない）
	// ---------------------------------------------------------------------

	@Test
	void 商品が無いカテゴリは返さない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "期間限定", 2);
		insertDish(11, 1, "三日月バーガー", 980, 1);

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[*].categoryId", contains(1)));
	}

	@Test
	void 商品がすべて非表示か削除済みのカテゴリは返さない() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertCategory(2, "期間限定", 2);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(21, 2, "月見バーガー", 1080, 1);
		insertDish(22, 2, "秋限定シェイク", 600, 2);
		jdbcTemplate.update("UPDATE dishes SET visible = FALSE WHERE id = 21");
		jdbcTemplate.update("UPDATE dishes SET deleted = TRUE WHERE id = 22");

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[*].categoryId", contains(1)));
	}

	@Test
	void 商品がすべて売り切れのカテゴリは返す() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		jdbcTemplate.update("UPDATE dishes SET sold_out = TRUE WHERE id = 11");

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[*].categoryId", contains(1)))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].soldOut").value(true));
	}

	@Test
	void 論理削除したカテゴリは商品が残っていても返さない() throws Exception {
		insertCategory(1, "バーガー", 1);
		jdbcTemplate.update("INSERT INTO categories (id, name, sort_order, deleted) VALUES (2, '旧メニュー', 2, TRUE)");
		insertDish(11, 1, "三日月バーガー", 980, 1);
		insertDish(21, 2, "旧バーガー", 900, 1);

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[*].categoryId", contains(1)))
				.andExpect(jsonPath("$.data.categories[0].dishes[*].dishId", contains(11)));
	}

	@Test
	void 商品が1件も無ければ空の配列を返す() throws Exception {
		insertCategory(1, "バーガー", 1);

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.categories", hasSize(0)));
	}

	// ---------------------------------------------------------------------
	// 店舗側の変更の反映（US-20、US-21）
	// ---------------------------------------------------------------------

	@Test
	void 店舗側で価格と名前を変えると次の取得で新しい値になる() throws Exception {
		insertCategory(1, "バーガー", 1);
		insertDish(11, 1, "三日月バーガー", 980, 1);
		jdbcTemplate.update("UPDATE dishes SET name = '新・三日月バーガー', price = 1050 WHERE id = 11");

		mockMvc.perform(get(MENU))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.categories[0].dishes[0].name").value("新・三日月バーガー"))
				.andExpect(jsonPath("$.data.categories[0].dishes[0].price").value(1050));
	}

	// ---------------------------------------------------------------------
	// テストデータ
	// ---------------------------------------------------------------------

	private void insertCategory(long id, String name, int sortOrder) {
		jdbcTemplate.update("INSERT INTO categories (id, name, sort_order) VALUES (?, ?, ?)", id, name, sortOrder);
	}

	private void insertDish(long id, long categoryId, String name, int price, int sortOrder) {
		jdbcTemplate.update("INSERT INTO dishes (id, category_id, name, price, sort_order) VALUES (?, ?, ?, ?, ?)",
				id, categoryId, name, price, sortOrder);
	}
}
