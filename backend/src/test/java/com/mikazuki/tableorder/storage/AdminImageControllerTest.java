package com.mikazuki.tableorder.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.mikazuki.tableorder.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

/**
 * メニュー管理画面（SC-S-05）の商品画像のアップロード API（F-S-10、US-20 受け入れ条件 1、API 詳細仕様 5.23）。
 * 保存先は一時ディレクトリに切り替え、リポジトリの uploads/ を汚さない。
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminImageControllerTest {

	/** マイグレーションで登録する初期パスワード（技術設計書 7.6） */
	private static final String INITIAL_PASSWORD = "a1234567";
	private static final String CSRF_COOKIE = "XSRF-TOKEN";
	private static final String CSRF_HEADER = "X-XSRF-TOKEN";
	private static final String URL = "/api/admin/images";
	private static final int MAX_BYTES = 2 * 1024 * 1024;
	private static final String DISH_IMAGE_URL = "^/images/dishes/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.";

	@TempDir
	static Path storageDir;

	@DynamicPropertySource
	static void storageProperties(DynamicPropertyRegistry registry) {
		registry.add("app.storage.local-dir", () -> storageDir.toString());
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

	@LocalServerPort
	private int port;

	private MockHttpSession session;
	private Cookie csrfCookie;

	@BeforeEach
	void setUp() throws Exception {
		jdbcTemplate.update(
				"UPDATE admin_account SET failed_login_count = 0, locked_until = NULL, lock_count = 0 WHERE id = 1");
		clearStorage();
		login();
	}

	// ---------------------------------------------------------------------
	// 認証・CSRF（API 詳細仕様 1.1）
	// ---------------------------------------------------------------------

	@Test
	void 未ログインでは画像をアップロードできない() throws Exception {
		mockMvc.perform(multipart(URL).file(file("a.png", "image/png", png(100)))
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		assertThat(savedFiles()).isEmpty();
	}

	@Test
	void CSRFトークンが無いと画像をアップロードできない() throws Exception {
		mockMvc.perform(multipart(URL).file(file("a.png", "image/png", png(100))).session(session))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(savedFiles()).isEmpty();
	}

	// ---------------------------------------------------------------------
	// 受け付ける形式（API 詳細仕様 1.2）
	// ---------------------------------------------------------------------

	@Test
	void JPEGをアップロードすると保存してパスを返す() throws Exception {
		byte[] bytes = jpeg(1000);

		String imageUrl = expectSaved(upload(file("burger.jpg", "image/jpeg", bytes)), "jpg");

		assertThat(Files.readAllBytes(savedPath(imageUrl))).isEqualTo(bytes);
	}

	@Test
	void PNGをアップロードすると保存してパスを返す() throws Exception {
		byte[] bytes = png(1000);

		String imageUrl = expectSaved(upload(file("burger.png", "image/png", bytes)), "png");

		assertThat(Files.readAllBytes(savedPath(imageUrl))).isEqualTo(bytes);
	}

	@Test
	void WebPをアップロードすると保存してパスを返す() throws Exception {
		byte[] bytes = webp(1000);

		String imageUrl = expectSaved(upload(file("burger.webp", "image/webp", bytes)), "webp");

		assertThat(Files.readAllBytes(savedPath(imageUrl))).isEqualTo(bytes);
	}

	@Test
	void 形式はファイルの中身で判定しファイル名や送られた種類は使わない() throws Exception {
		// 中身は PNG だが、名前と Content-Type は JPEG
		expectSaved(upload(file("burger.jpg", "image/jpeg", png(100))), "png");
	}

	@Test
	void 同じ画像を2回アップロードすると別のパスになる() throws Exception {
		byte[] bytes = png(100);

		String first = expectSaved(upload(file("a.png", "image/png", bytes)), "png");
		String second = expectSaved(upload(file("a.png", "image/png", bytes)), "png");

		assertThat(first).isNotEqualTo(second);
		assertThat(savedFiles()).hasSize(2);
	}

	@Test
	void アップロードしたファイル名は保存先に使わない() throws Exception {
		String imageUrl = expectSaved(upload(file("../../evil.png", "image/png", png(100))), "png");

		assertThat(imageUrl).doesNotContain("evil").doesNotContain("..");
		assertThat(savedPath(imageUrl).normalize()).startsWith(storageDir);
		assertThat(Files.exists(storageDir.getParent().resolve("evil.png"))).isFalse();
	}

	@Test
	void 保存した画像はログインしなくても取得できる() throws Exception {
		byte[] bytes = png(500);
		String imageUrl = expectSaved(upload(file("a.png", "image/png", bytes)), "png");

		// 顧客側のメニューからも参照するため、認証なしで配信する
		mockMvc.perform(get(imageUrl))
				.andExpect(status().isOk())
				.andExpect(content().bytes(bytes));
	}

	@Test
	void 存在しない画像はNOT_FOUND() throws Exception {
		mockMvc.perform(get("/images/dishes/00000000-0000-0000-0000-000000000000.png"))
				.andExpect(status().isNotFound());
	}

	@Test
	void GIFは形式エラーで保存しない() throws Exception {
		byte[] gif = withHeader("GIF89a".getBytes(StandardCharsets.US_ASCII), 100);

		expectFileError(upload(file("a.gif", "image/gif", gif)), "JPEG、PNG、WebP");
		assertThat(savedFiles()).isEmpty();
	}

	@Test
	void 画像でないファイルは名前や種類が画像でも形式エラー() throws Exception {
		byte[] text = "これは画像ではありません".getBytes(StandardCharsets.UTF_8);

		expectFileError(upload(file("a.png", "image/png", text)), "JPEG、PNG、WebP");
		assertThat(savedFiles()).isEmpty();
	}

	@Test
	void WebPでないRIFF形式は形式エラー() throws Exception {
		byte[] wav = new byte[100];
		System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, wav, 0, 4);
		System.arraycopy("WAVE".getBytes(StandardCharsets.US_ASCII), 0, wav, 8, 4);

		expectFileError(upload(file("a.webp", "image/webp", wav)), "JPEG、PNG、WebP");
		assertThat(savedFiles()).isEmpty();
	}

	@Test
	void 先頭のバイト列より短いファイルは形式エラー() throws Exception {
		expectFileError(upload(file("a.webp", "image/webp", "RIFF".getBytes(StandardCharsets.US_ASCII))),
				"JPEG、PNG、WebP");
		expectFileError(upload(file("a.png", "image/png", new byte[] { (byte) 0x89, 'P' })), "JPEG、PNG、WebP");
		assertThat(savedFiles()).isEmpty();
	}

	// ---------------------------------------------------------------------
	// 大きさ（API 詳細仕様 1.2）
	// ---------------------------------------------------------------------

	@Test
	void ちょうど2MBの画像はアップロードできる() throws Exception {
		expectSaved(upload(file("a.png", "image/png", png(MAX_BYTES))), "png");
	}

	@Test
	void 画像が2MBを1バイトでも超えると大きさのエラーで保存しない() throws Exception {
		expectFileError(upload(file("a.png", "image/png", png(MAX_BYTES + 1))), "2MB 以下");
		assertThat(savedFiles()).isEmpty();
	}

	@Test
	void 空のファイルは未選択のエラー() throws Exception {
		expectFileError(upload(file("a.png", "image/png", new byte[0])), "画像を選択してください");
		assertThat(savedFiles()).isEmpty();
	}

	@Test
	void ファイルが無ければ未選択のエラー() throws Exception {
		expectFileError(mockMvc.perform(withCsrf(multipart(URL))), "画像を選択してください");
	}

	@Test
	void 別の名前で送ったファイルは受け取らない() throws Exception {
		MockMultipartFile other = new MockMultipartFile("image", "a.png", "image/png", png(100));

		expectFileError(mockMvc.perform(withCsrf(multipart(URL).file(other))), "画像を選択してください");
		assertThat(savedFiles()).isEmpty();
	}

	@Test
	void multipartでないリクエストは入力エラー() throws Exception {
		mockMvc.perform(post(URL).session(session)
				.cookie(csrfCookie)
				.header(CSRF_HEADER, csrfCookie.getValue())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"file\":\"abc\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.data.fields[0].field").value("file"));
		assertThat(savedFiles()).isEmpty();
	}

	/**
	 * 2MB を超え multipart の上限（5MB）以下の画像。起動したサーバーに HTTP で送り、
	 * 実際の multipart の解析を通っても大きさの理由を返すことを確かめる。
	 */
	@Test
	void 起動したサーバーに2MBを超える画像を送ると大きさの理由を返す() throws Exception {
		HttpResponse<String> response = httpUpload(png(3 * 1024 * 1024));

		expectHttpSizeError(response);
	}

	// multipart の上限（5MB）を超える本文は、Tomcat が読まずに接続を閉じるためレスポンスを受け取れない。
	// 画面は送る前に 2MB を確かめるため、この動作で問題ないとする（2026-11-29 ユーザー判断）。テストはしない。

	private void expectHttpSizeError(HttpResponse<String> response) throws IOException {
		assertThat(response.statusCode()).isEqualTo(400);
		assertThat((String) JsonPath.read(response.body(), "$.code")).isEqualTo("VALIDATION_ERROR");
		assertThat((String) JsonPath.read(response.body(), "$.data.fields[0].field")).isEqualTo("file");
		assertThat((String) JsonPath.read(response.body(), "$.data.fields[0].message")).contains("2MB 以下");
		assertThat(savedFiles()).isEmpty();
	}

	// ---------------------------------------------------------------------
	// ヘルパー
	// ---------------------------------------------------------------------

	/** 起動したサーバーにログインし、画像を multipart/form-data で送る */
	private HttpResponse<String> httpUpload(byte[] image) throws Exception {
		HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		String csrf = httpLogin(client);

		String boundary = "----test-boundary";
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		body.write(("--" + boundary + "\r\n"
				+ "Content-Disposition: form-data; name=\"file\"; filename=\"big.png\"\r\n"
				+ "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
		body.write(image);
		body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));

		return client.send(HttpRequest.newBuilder(uri(URL))
				.header("Content-Type", "multipart/form-data; boundary=" + boundary)
				.header(CSRF_HEADER, csrf)
				.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
				.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
	}

	/** 201 で /images/dishes/{UUID}.{拡張子} を返し、ファイルが保存されたことを確かめてパスを返す */
	private String expectSaved(ResultActions actions, String extension) throws Exception {
		MvcResult result = actions.andExpect(status().isCreated())
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.data.imageUrl").value(matchesPattern(DISH_IMAGE_URL + extension + "$")))
				.andReturn();
		String imageUrl = JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8),
				"$.data.imageUrl");
		assertThat(savedPath(imageUrl)).exists();
		return imageUrl;
	}

	private void expectFileError(ResultActions actions, String messagePart) throws Exception {
		actions.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.message").value("入力内容を確認してください"))
				.andExpect(jsonPath("$.data.fields", hasSize(1)))
				.andExpect(jsonPath("$.data.fields[0].field").value("file"))
				.andExpect(jsonPath("$.data.fields[0].message")
						.value(org.hamcrest.Matchers.containsString(messagePart)));
	}

	private ResultActions upload(MockMultipartFile file) throws Exception {
		return mockMvc.perform(withCsrf(multipart(URL).file(file)));
	}

	private MockMultipartHttpServletRequestBuilder withCsrf(MockMultipartHttpServletRequestBuilder builder) {
		builder.session(session).cookie(csrfCookie).header(CSRF_HEADER, csrfCookie.getValue());
		return builder;
	}

	private static MockMultipartFile file(String fileName, String contentType, byte[] bytes) {
		return new MockMultipartFile("file", fileName, contentType, bytes);
	}

	private static byte[] jpeg(int size) {
		return withHeader(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 }, size);
	}

	private static byte[] png(int size) {
		return withHeader(new byte[] { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' }, size);
	}

	private static byte[] webp(int size) {
		byte[] bytes = withHeader("RIFF".getBytes(StandardCharsets.US_ASCII), size);
		System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, bytes, 8, 4);
		return bytes;
	}

	/** 先頭が header で、全体が size バイトのデータ */
	private static byte[] withHeader(byte[] header, int size) {
		byte[] bytes = Arrays.copyOf(header, size);
		for (int i = header.length; i < size; i++) {
			bytes[i] = (byte) i;
		}
		return bytes;
	}

	private static Path savedPath(String imageUrl) {
		return storageDir.resolve(imageUrl.substring("/images/".length()));
	}

	private static List<Path> savedFiles() throws IOException {
		if (!Files.exists(storageDir)) {
			return List.of();
		}
		try (Stream<Path> files = Files.walk(storageDir)) {
			return files.filter(Files::isRegularFile).toList();
		}
	}

	private static void clearStorage() throws IOException {
		for (Path file : savedFiles()) {
			Files.delete(file);
		}
	}

	private URI uri(String path) {
		return URI.create("http://localhost:" + port + path);
	}

	/** 起動したサーバーにログインし、以降に使う CSRF トークンを返す */
	private String httpLogin(HttpClient client) throws Exception {
		client.send(HttpRequest.newBuilder(uri("/api/admin/auth/me")).GET().build(),
				HttpResponse.BodyHandlers.discarding());
		HttpResponse<String> login = client.send(HttpRequest.newBuilder(uri("/api/admin/auth/login"))
				.header("Content-Type", "application/json")
				.header(CSRF_HEADER, csrfFrom(client))
				.POST(HttpRequest.BodyPublishers.ofString("{\"password\":\"" + INITIAL_PASSWORD + "\"}"))
				.build(), HttpResponse.BodyHandlers.ofString());
		assertThat(login.statusCode()).isEqualTo(200);
		// ログインで CSRF トークンが作り直される
		return csrfFrom(client);
	}

	private static String csrfFrom(HttpClient client) {
		CookieManager cookies = (CookieManager) client.cookieHandler().orElseThrow();
		return cookies.getCookieStore().getCookies().stream()
				.filter(cookie -> cookie.getName().equals(CSRF_COOKIE))
				.map(HttpCookie::getValue)
				.reduce((first, second) -> second)
				.orElseThrow();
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
