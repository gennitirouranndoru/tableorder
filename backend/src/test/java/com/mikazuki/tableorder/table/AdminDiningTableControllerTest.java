package com.mikazuki.tableorder.table;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.mikazuki.tableorder.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

/**
 * テーブル管理・QR コード画面（SC-S-06）のテーブル管理 API
 * （F-S-11、F-S-12、US-22〜US-24、API 詳細仕様 5.24〜5.28）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminDiningTableControllerTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";
	private static final String CSRF_COOKIE = "XSRF-TOKEN";
	private static final String CSRF_HEADER = "X-XSRF-TOKEN";
	private static final String BASE = "/api/admin/tables";

	/** 128 ビットの乱数を Base64URL（パディングなし）で表した 22 文字（技術設計書 7.1） */
	private static final String TOKEN_PATTERN = "^[A-Za-z0-9_-]{22}$";

	/** 絵文字（ハンバーガー）。UTF-16 ではサロゲートペアの 2 単位、文字としては 1 文字 */
	private static final String EMOJI = new String(Character.toChars(0x1F354));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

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
		jdbcTemplate.update(
				"UPDATE admin_account SET failed_login_count = 0, locked_until = NULL, lock_count = 0 WHERE id = 1");
		login();
	}

	// ---------------------------------------------------------------------
	// 認証・CSRF（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@Test
	void 未ログインではテーブル一覧を取得できない() throws Exception {
		mockMvc.perform(get(BASE))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void 未ログインではQRコードを再発行できない() throws Exception {
		insertTable(1, "A-1", false);
		Cookie anonymousCsrf = mockMvc.perform(get("/api/admin/auth/me")).andReturn().getResponse()
				.getCookie(CSRF_COOKIE);

		mockMvc.perform(post(BASE + "/1/regenerate-token")
				.cookie(anonymousCsrf)
				.header(CSRF_HEADER, anonymousCsrf.getValue()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		assertThat(tokenOf(1)).isEqualTo(token(1));
	}

	@Test
	void CSRFトークンが無いとテーブルを追加できない() throws Exception {
		mockMvc.perform(post(BASE).session(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"A-1\"}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(countTables()).isZero();
	}

	@Test
	void CSRFトークンが無いとテーブルを削除できない() throws Exception {
		insertTable(1, "A-1", false);

		mockMvc.perform(delete(BASE + "/1").session(session))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(isDeleted(1)).isFalse();
	}

	@Test
	void CSRFトークンが無いとQRコードを再発行できない() throws Exception {
		insertTable(1, "A-1", false);

		mockMvc.perform(post(BASE + "/1/regenerate-token").session(session))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(tokenOf(1)).isEqualTo(token(1));
	}

	// ---------------------------------------------------------------------
	// 形式の誤り
	// ---------------------------------------------------------------------

	@Test
	void パスのテーブルIDが数値でないと入力エラーになる() throws Exception {
		send(put(BASE + "/abc"), "{\"name\":\"A-1\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("tableId"));
		send(delete(BASE + "/abc"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		send(post(BASE + "/abc/regenerate-token"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void JSONとして読めない本文では追加できない() throws Exception {
		send(post(BASE), "{\"name\":")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		assertThat(countTables()).isZero();
	}

	// ---------------------------------------------------------------------
	// 一覧（API 詳細仕様 5.24、2.9）
	// ---------------------------------------------------------------------

	@Test
	void テーブルが無いときは空の配列を返す() throws Exception {
		mockMvc.perform(get(BASE).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.tables", hasSize(0)));
	}

	@Test
	void 一覧はテーブル名の昇順で論理削除を含まない() throws Exception {
		insertTable(1, "B-1", false);
		insertTable(2, "A-2", false);
		insertTable(3, "A-1", false);
		insertTable(4, "A-0", true);

		mockMvc.perform(get(BASE).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables", hasSize(3)))
				.andExpect(jsonPath("$.data.tables[*].tableId").value(contains(3, 2, 1)))
				.andExpect(jsonPath("$.data.tables[*].tableName").value(contains("A-1", "A-2", "B-1")));
	}

	@Test
	void 一覧の各テーブルはトークンとQRコードのパスを持つ() throws Exception {
		insertTable(1, "A-1", false);

		mockMvc.perform(get(BASE).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables[0].tableId").value(1))
				.andExpect(jsonPath("$.data.tables[0].tableName").value("A-1"))
				.andExpect(jsonPath("$.data.tables[0].tableToken").value(token(1)))
				.andExpect(jsonPath("$.data.tables[0].entryPath").value("/t/" + token(1)))
				.andExpect(jsonPath("$.data.tables[0].displayStatus").value("VACANT"));
	}

	@Test
	void 一覧の表示状態は利用セッションに合わせる() throws Exception {
		insertTable(1, "A-1", false);
		insertTable(2, "A-2", false);
		insertTable(3, "A-3", false);
		insertTable(4, "A-4", false);
		insertOpenSession(10, 2, false);
		insertOpenSession(20, 3, true);
		// 会計済み・強制クローズの利用だけなら空席
		insertClosedSession(30, 4, "PAID");
		insertClosedSession(31, 4, "FORCE_CLOSED");

		mockMvc.perform(get(BASE).session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables[*].displayStatus")
						.value(contains("VACANT", "IN_USE", "CHECKOUT_REQUESTED", "VACANT")));
	}

	// ---------------------------------------------------------------------
	// 追加（API 詳細仕様 5.25、US-22 受け入れ条件 1）
	// ---------------------------------------------------------------------

	@Test
	void テーブルを追加すると空席としてトークン付きで返す() throws Exception {
		MvcResult result = send(post(BASE), "{\"name\":\"A-1\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("テーブルを追加しました"))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.tableToken").value(matchesPattern(TOKEN_PATTERN)))
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"))
				.andReturn();

		long tableId = ((Number) read(result, "$.data.tableId")).longValue();
		String tableToken = read(result, "$.data.tableToken");
		assertThat((String) read(result, "$.data.entryPath")).isEqualTo("/t/" + tableToken);
		assertThat(nameOf(tableId)).isEqualTo("A-1");
		assertThat(tokenOf(tableId)).isEqualTo(tableToken);
		assertThat(isDeleted(tableId)).isFalse();
	}

	@Test
	void 追加したテーブルはダッシュボードに空席として表示される() throws Exception {
		MvcResult result = send(post(BASE), "{\"name\":\"カウンター 3\"}")
				.andExpect(status().isCreated())
				.andReturn();
		long tableId = ((Number) read(result, "$.data.tableId")).longValue();

		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tables", hasSize(1)))
				.andExpect(jsonPath("$.data.tables[0].tableId").value(tableId))
				.andExpect(jsonPath("$.data.tables[0].tableName").value("カウンター 3"))
				.andExpect(jsonPath("$.data.tables[0].displayStatus").value("VACANT"));
	}

	@Test
	void 追加するたびに異なるトークンを発行する() throws Exception {
		Set<String> tokens = new HashSet<>();
		for (int i = 1; i <= 5; i++) {
			MvcResult result = send(post(BASE), "{\"name\":\"A-" + i + "\"}")
					.andExpect(status().isCreated())
					.andReturn();
			tokens.add(read(result, "$.data.tableToken"));
		}

		assertThat(tokens).hasSize(5);
	}

	@Test
	void テーブル名の前後の空白は除いて保存する() throws Exception {
		// 全角の空白も除く（API 詳細仕様 1.2）
		MvcResult result = send(post(BASE), "{\"name\":\" 　A-1　 \"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andReturn();

		assertThat(nameOf(((Number) read(result, "$.data.tableId")).longValue())).isEqualTo("A-1");
	}

	@Test
	void テーブル名は30文字まで追加できる() throws Exception {
		send(post(BASE), "{\"name\":\"" + "あ".repeat(30) + "\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.tableName").value("あ".repeat(30)));
	}

	@Test
	void 空白を除いて30文字ならテーブル名として追加できる() throws Exception {
		send(post(BASE), "{\"name\":\"  " + "a".repeat(30) + "  \"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.tableName").value("a".repeat(30)));
	}

	@Test
	void 絵文字だけのテーブル名も30文字まで追加できる() throws Exception {
		// 「文字」はサロゲートペアを 1 文字として数える（DB の VARCHAR(30) と同じ数え方）
		String name = EMOJI.repeat(30);

		send(post(BASE), "{\"name\":\"" + name + "\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.tableName").value(name));
	}

	@Test
	void 絵文字だけのテーブル名でも31文字だと追加できない() throws Exception {
		assertNameValidationError(send(post(BASE), "{\"name\":\"" + EMOJI.repeat(31) + "\"}"));
		assertThat(countTables()).isZero();
	}

	@Test
	void テーブル名が31文字だと追加できない() throws Exception {
		assertNameValidationError(send(post(BASE), "{\"name\":\"" + "あ".repeat(31) + "\"}"));
		assertThat(countTables()).isZero();
	}

	@Test
	void テーブル名が空文字だと追加できない() throws Exception {
		assertNameValidationError(send(post(BASE), "{\"name\":\"\"}"));
		assertThat(countTables()).isZero();
	}

	@Test
	void テーブル名が空白だけだと追加できない() throws Exception {
		assertNameValidationError(send(post(BASE), "{\"name\":\" 　 \"}"));
		assertThat(countTables()).isZero();
	}

	@Test
	void テーブル名が無いと追加できない() throws Exception {
		assertNameValidationError(send(post(BASE), "{}"));
		assertThat(countTables()).isZero();
	}

	@Test
	void テーブル名がnullだと追加できない() throws Exception {
		assertNameValidationError(send(post(BASE), "{\"name\":null}"));
		assertThat(countTables()).isZero();
	}

	@Test
	void 同じ名前のテーブルは追加できない() throws Exception {
		insertTable(1, "A-1", false);

		assertDuplicateNameError(send(post(BASE), "{\"name\":\"A-1\"}"));
		assertThat(countTables()).isEqualTo(1);
	}

	@Test
	void 空白を除くと同じ名前になるテーブルは追加できない() throws Exception {
		insertTable(1, "A-1", false);

		assertDuplicateNameError(send(post(BASE), "{\"name\":\"  A-1  \"}"));
		assertThat(countTables()).isEqualTo(1);
	}

	@Test
	void 削除したテーブルと同じ名前なら追加できる() throws Exception {
		insertTable(1, "A-1", true);

		send(post(BASE), "{\"name\":\"A-1\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.tableName").value("A-1"));
	}

	// ---------------------------------------------------------------------
	// 更新（API 詳細仕様 5.26）
	// ---------------------------------------------------------------------

	@Test
	void テーブル名を変更してもトークンは変わらない() throws Exception {
		insertTable(1, "A-1", false);

		send(put(BASE + "/1"), "{\"name\":\"カウンター 1\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("更新しました"))
				.andExpect(jsonPath("$.data.tableId").value(1))
				.andExpect(jsonPath("$.data.tableName").value("カウンター 1"))
				.andExpect(jsonPath("$.data.tableToken").value(token(1)))
				.andExpect(jsonPath("$.data.entryPath").value("/t/" + token(1)))
				.andExpect(jsonPath("$.data.displayStatus").value("VACANT"));

		assertThat(nameOf(1)).isEqualTo("カウンター 1");
		assertThat(tokenOf(1)).isEqualTo(token(1));
	}

	@Test
	void 利用中のテーブルも名前を変更できる() throws Exception {
		insertTable(1, "A-1", false);
		insertOpenSession(10, 1, false);

		send(put(BASE + "/1"), "{\"name\":\"A-9\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tableName").value("A-9"))
				.andExpect(jsonPath("$.data.displayStatus").value("IN_USE"));

		assertThat(nameOf(1)).isEqualTo("A-9");
	}

	@Test
	void 同じ名前のまま更新できる() throws Exception {
		insertTable(1, "A-1", false);

		send(put(BASE + "/1"), "{\"name\":\"A-1\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tableName").value("A-1"));
	}

	@Test
	void 更新でもテーブル名の前後の空白を除く() throws Exception {
		insertTable(1, "A-1", false);

		send(put(BASE + "/1"), "{\"name\":\"　B-1 \"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tableName").value("B-1"));

		assertThat(nameOf(1)).isEqualTo("B-1");
	}

	@Test
	void ほかのテーブルと同じ名前には変更できない() throws Exception {
		insertTable(1, "A-1", false);
		insertTable(2, "A-2", false);

		assertDuplicateNameError(send(put(BASE + "/2"), "{\"name\":\"A-1\"}"));
		assertThat(nameOf(2)).isEqualTo("A-2");
	}

	@Test
	void 削除したテーブルと同じ名前には変更できる() throws Exception {
		insertTable(1, "A-1", true);
		insertTable(2, "A-2", false);

		send(put(BASE + "/2"), "{\"name\":\"A-1\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tableName").value("A-1"));
	}

	@Test
	void 更新でテーブル名が31文字だと変更できない() throws Exception {
		insertTable(1, "A-1", false);

		assertNameValidationError(send(put(BASE + "/1"), "{\"name\":\"" + "あ".repeat(31) + "\"}"));
		assertThat(nameOf(1)).isEqualTo("A-1");
	}

	@Test
	void 更新でテーブル名が空白だけだと変更できない() throws Exception {
		insertTable(1, "A-1", false);

		assertNameValidationError(send(put(BASE + "/1"), "{\"name\":\"   \"}"));
		assertThat(nameOf(1)).isEqualTo("A-1");
	}

	@Test
	void 存在しないテーブルは更新できない() throws Exception {
		send(put(BASE + "/999"), "{\"name\":\"A-1\"}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.data").doesNotExist());
	}

	@Test
	void 削除したテーブルは更新できない() throws Exception {
		insertTable(1, "A-1", true);

		send(put(BASE + "/1"), "{\"name\":\"A-9\"}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));

		assertThat(nameOf(1)).isEqualTo("A-1");
	}

	// ---------------------------------------------------------------------
	// 削除（API 詳細仕様 5.27、US-22 受け入れ条件 2）
	// ---------------------------------------------------------------------

	@Test
	void 空席のテーブルを論理削除する() throws Exception {
		insertTable(1, "A-1", false);

		send(delete(BASE + "/1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("削除しました"))
				.andExpect(jsonPath("$.data").doesNotExist());

		// 行は残し、削除フラグだけを立てる
		assertThat(countTables()).isEqualTo(1);
		assertThat(isDeleted(1)).isTrue();
		mockMvc.perform(get(BASE).session(session))
				.andExpect(jsonPath("$.data.tables", hasSize(0)));
	}

	@Test
	void 削除したテーブルはダッシュボードに表示されない() throws Exception {
		insertTable(1, "A-1", false);
		insertTable(2, "A-2", false);

		send(delete(BASE + "/1")).andExpect(status().isOk());

		mockMvc.perform(get("/api/admin/dashboard").session(session))
				.andExpect(jsonPath("$.data.tables", hasSize(1)))
				.andExpect(jsonPath("$.data.tables[0].tableId").value(2));
	}

	@Test
	void 会計済みや強制クローズの利用だけなら削除できる() throws Exception {
		insertTable(1, "A-1", false);
		insertClosedSession(10, 1, "PAID");
		insertClosedSession(11, 1, "FORCE_CLOSED");

		send(delete(BASE + "/1")).andExpect(status().isOk());

		assertThat(isDeleted(1)).isTrue();
	}

	@Test
	void 利用中のテーブルは削除できず理由を返す() throws Exception {
		insertTable(1, "A-1", false);
		insertOpenSession(10, 1, false);

		send(delete(BASE + "/1"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TABLE_IN_USE"))
				.andExpect(jsonPath("$.message").value(containsString("利用中")))
				.andExpect(jsonPath("$.data").doesNotExist());

		assertThat(isDeleted(1)).isFalse();
	}

	@Test
	void 会計待ちのテーブルは削除できない() throws Exception {
		insertTable(1, "A-1", false);
		insertOpenSession(10, 1, true);

		send(delete(BASE + "/1"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TABLE_IN_USE"));

		assertThat(isDeleted(1)).isFalse();
	}

	@Test
	void 存在しないテーブルは削除できない() throws Exception {
		send(delete(BASE + "/999"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void 削除済みのテーブルはもう一度削除できない() throws Exception {
		insertTable(1, "A-1", true);

		send(delete(BASE + "/1"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	// ---------------------------------------------------------------------
	// QR コードの再発行（API 詳細仕様 5.28、US-24）
	// ---------------------------------------------------------------------

	@Test
	void 再発行すると新しいトークンになり古いトークンは使えなくなる() throws Exception {
		insertTable(1, "A-1", false);

		MvcResult result = send(post(BASE + "/1/regenerate-token"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("QR コードを再発行しました"))
				.andExpect(jsonPath("$.data.tableId").value(1))
				.andExpect(jsonPath("$.data.tableName").value("A-1"))
				.andExpect(jsonPath("$.data.tableToken").value(matchesPattern(TOKEN_PATTERN)))
				.andReturn();

		String newToken = read(result, "$.data.tableToken");
		assertThat(newToken).isNotEqualTo(token(1));
		assertThat((String) read(result, "$.data.entryPath")).isEqualTo("/t/" + newToken);
		assertThat(tokenOf(1)).isEqualTo(newToken);
		// 古いトークンを持つテーブルは無くなる（顧客 API での確認は US-01 の実装後）
		assertThat(countTablesByToken(token(1))).isZero();
		assertThat(nameOf(1)).isEqualTo("A-1");
	}

	@Test
	void 再発行の結果は表示状態を含まない() throws Exception {
		insertTable(1, "A-1", false);

		send(post(BASE + "/1/regenerate-token"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.displayStatus").doesNotExist());
	}

	@Test
	void 再発行のあと一覧には新しいトークンが表示される() throws Exception {
		insertTable(1, "A-1", false);

		MvcResult result = send(post(BASE + "/1/regenerate-token"))
				.andExpect(status().isOk())
				.andReturn();
		String newToken = read(result, "$.data.tableToken");

		mockMvc.perform(get(BASE).session(session))
				.andExpect(jsonPath("$.data.tables[0].tableToken").value(newToken))
				.andExpect(jsonPath("$.data.tables[0].entryPath").value("/t/" + newToken));
	}

	@Test
	void 再発行するたびにトークンが変わる() throws Exception {
		insertTable(1, "A-1", false);

		String first = read(send(post(BASE + "/1/regenerate-token")).andReturn(), "$.data.tableToken");
		String second = read(send(post(BASE + "/1/regenerate-token")).andReturn(), "$.data.tableToken");

		assertThat(first).isNotEqualTo(token(1));
		assertThat(second).isNotEqualTo(first);
		assertThat(tokenOf(1)).isEqualTo(second);
	}

	@Test
	void 会計済みや強制クローズの利用だけなら再発行できる() throws Exception {
		insertTable(1, "A-1", false);
		insertClosedSession(10, 1, "PAID");
		insertClosedSession(11, 1, "FORCE_CLOSED");

		send(post(BASE + "/1/regenerate-token")).andExpect(status().isOk());

		assertThat(tokenOf(1)).isNotEqualTo(token(1));
	}

	@Test
	void 利用中のテーブルは再発行できず利用の終了が必要だと返す() throws Exception {
		insertTable(1, "A-1", false);
		insertOpenSession(10, 1, false);

		send(post(BASE + "/1/regenerate-token"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TABLE_IN_USE"))
				.andExpect(jsonPath("$.message").value(containsString("会計または強制クローズ")))
				.andExpect(jsonPath("$.data").doesNotExist());

		assertThat(tokenOf(1)).isEqualTo(token(1));
	}

	@Test
	void 会計待ちのテーブルは再発行できない() throws Exception {
		insertTable(1, "A-1", false);
		insertOpenSession(10, 1, true);

		send(post(BASE + "/1/regenerate-token"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TABLE_IN_USE"))
				.andExpect(jsonPath("$.message").value(containsString("会計または強制クローズ")));

		assertThat(tokenOf(1)).isEqualTo(token(1));
	}

	@Test
	void 存在しないテーブルは再発行できない() throws Exception {
		send(post(BASE + "/999/regenerate-token"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void 削除したテーブルは再発行できない() throws Exception {
		insertTable(1, "A-1", true);

		send(post(BASE + "/1/regenerate-token"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));

		assertThat(tokenOf(1)).isEqualTo(token(1));
	}

	// ---------------------------------------------------------------------
	// 排他制御（技術設計書 5.5）
	// ---------------------------------------------------------------------

	@Test
	void 利用開始の処理中に削除しても利用中のテーブルは削除しない() throws Exception {
		insertTable(1, "A-1", false);
		CompletableFuture<Void> sessionStart = startSessionHoldingTableLock(1);

		send(delete(BASE + "/1"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TABLE_IN_USE"));

		sessionStart.get(10, TimeUnit.SECONDS);
		assertThat(isDeleted(1)).isFalse();
	}

	@Test
	void 利用開始の処理中に再発行しても利用中のテーブルは再発行しない() throws Exception {
		insertTable(1, "A-1", false);
		CompletableFuture<Void> sessionStart = startSessionHoldingTableLock(1);

		send(post(BASE + "/1/regenerate-token"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("TABLE_IN_USE"));

		sessionStart.get(10, TimeUnit.SECONDS);
		assertThat(tokenOf(1)).isEqualTo(token(1));
	}

	// ---------------------------------------------------------------------
	// 補助
	// ---------------------------------------------------------------------

	private void assertNameValidationError(ResultActions actions) throws Exception {
		actions.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("name"));
	}

	private void assertDuplicateNameError(ResultActions actions) throws Exception {
		actions.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields", hasSize(1)))
				.andExpect(jsonPath("$.data.fields[0].field").value("name"))
				.andExpect(jsonPath("$.data.fields[0].message").value("同じ名前のテーブルがすでにあります"));
	}

	/**
	 * 利用開始と同じ手順を別のトランザクションで再現する。テーブルの行をロックしたことを確かめてから戻り、
	 * 少し待ってから OPEN の利用セッションを作ってコミットする。削除・再発行がロックを取らずに確かめると、
	 * 未コミットのセッションが見えずに処理してしまうため、テストが失敗する
	 */
	private CompletableFuture<Void> startSessionHoldingTableLock(long tableId) throws InterruptedException {
		CountDownLatch locked = new CountDownLatch(1);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		CompletableFuture<Void> future = CompletableFuture.runAsync(() -> transaction.executeWithoutResult(status -> {
			jdbcTemplate.queryForObject("SELECT id FROM dining_tables WHERE id = ? FOR UPDATE", Long.class, tableId);
			locked.countDown();
			try {
				Thread.sleep(500);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			insertOpenSession(10, tableId, false);
		}));
		assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
		return future;
	}

	/** テストで登録するテーブルのトークン（22 文字） */
	private static String token(long tableId) {
		return String.format("token%017d", tableId);
	}

	private void insertTable(long id, String name, boolean deleted) {
		jdbcTemplate.update("INSERT INTO dining_tables (id, name, table_token, deleted) VALUES (?, ?, ?, ?)",
				id, name, token(id), deleted);
	}

	private void insertOpenSession(long id, long tableId, boolean checkoutRequested) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, 2, 'OPEN', ?, '2026-11-28 19:00:00', NULL)
				""", id, sessionToken(id), tableId, checkoutRequested);
	}

	private void insertClosedSession(long id, long tableId, String status) {
		jdbcTemplate.update("""
				INSERT INTO table_sessions (id, session_token, table_id, guest_count, status, checkout_requested,
				                            started_at, closed_at)
				VALUES (?, ?, ?, 2, ?, FALSE, '2026-11-28 18:00:00', '2026-11-28 18:50:00')
				""", id, sessionToken(id), tableId, status);
	}

	private static String sessionToken(long id) {
		return String.format("session%015d", id);
	}

	private int countTables() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM dining_tables", Integer.class);
	}

	private int countTablesByToken(String tableToken) {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM dining_tables WHERE table_token = ?",
				Integer.class, tableToken);
	}

	private boolean isDeleted(long tableId) {
		return jdbcTemplate.queryForObject("SELECT deleted FROM dining_tables WHERE id = ?", Boolean.class, tableId);
	}

	private String nameOf(long tableId) {
		return jdbcTemplate.queryForObject("SELECT name FROM dining_tables WHERE id = ?", String.class, tableId);
	}

	private String tokenOf(long tableId) {
		return jdbcTemplate.queryForObject("SELECT table_token FROM dining_tables WHERE id = ?", String.class,
				tableId);
	}

	private static <T> T read(MvcResult result, String path) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), path);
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
