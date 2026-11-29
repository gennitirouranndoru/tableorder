package com.mikazuki.tableorder.session;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;

/**
 * 店舗側の利用セッション（API 詳細仕様 5.8〜5.11）。
 * 再開はテーブル単位の操作のため、パスは /tables 配下になる。
 */
@RestController
@RequestMapping("/api/admin")
public class AdminSessionController {

	private final AdminSessionService adminSessionService;

	public AdminSessionController(AdminSessionService adminSessionService) {
		this.adminSessionService = adminSessionService;
	}

	@GetMapping("/sessions/{sessionId}")
	public ApiResponse<SessionDetailResponse> getSessionDetail(@PathVariable long sessionId) {
		return ApiResponse.success(adminSessionService.getSessionDetail(sessionId));
	}

	@PostMapping("/sessions/{sessionId}/checkout")
	public ApiResponse<CloseSessionResponse> checkout(@PathVariable long sessionId) {
		return ApiResponse.success("会計済みにしました", adminSessionService.checkout(sessionId));
	}

	@PostMapping("/sessions/{sessionId}/force-close")
	public ApiResponse<CloseSessionResponse> forceClose(@PathVariable long sessionId) {
		return ApiResponse.success("利用を終了しました", adminSessionService.forceClose(sessionId));
	}

	@PostMapping("/tables/{tableId}/reopen-last-session")
	public ApiResponse<ReopenSessionResponse> reopenLastSession(@PathVariable long tableId) {
		return ApiResponse.success("利用を再開しました", adminSessionService.reopenLastSession(tableId));
	}
}
