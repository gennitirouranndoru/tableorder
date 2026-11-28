package com.mikazuki.tableorder.auth;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/**
 * 管理者のログイン・ログアウト・ログイン状態確認（API 詳細仕様 5.1〜5.3）。
 */
@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {

	private final AdminAuthService adminAuthService;
	private final AdminSessionManager adminSessionManager;

	public AdminAuthController(AdminAuthService adminAuthService, AdminSessionManager adminSessionManager) {
		this.adminAuthService = adminAuthService;
		this.adminSessionManager = adminSessionManager;
	}

	@PostMapping("/login")
	public ApiResponse<LoginStatusResponse> login(@Valid @RequestBody LoginRequest request,
			HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
		adminAuthService.verifyPassword(request.password());
		adminSessionManager.login(httpRequest, httpResponse);
		return ApiResponse.success("ログインしました", new LoginStatusResponse(true));
	}

	@PostMapping("/logout")
	public ApiResponse<Void> logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
		adminSessionManager.logout(httpRequest, httpResponse);
		return ApiResponse.success("ログアウトしました", null);
	}

	// 未ログインの場合は Spring Security が UNAUTHORIZED を返すため、ここに来るのはログイン済みのときだけ
	@GetMapping("/me")
	public ApiResponse<LoginStatusResponse> me() {
		return ApiResponse.success(new LoginStatusResponse(true));
	}
}
