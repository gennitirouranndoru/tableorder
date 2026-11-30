package com.mikazuki.tableorder.session;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;

/**
 * 顧客側の QR コードの読み取り先と利用開始（API 詳細仕様 4.1、4.2）。どちらも認証不要。
 * 現在の利用セッションの取得（4.3）はセッショントークンが必要。
 */
@RestController
@RequestMapping("/api/customer")
public class CustomerSessionController {

	private final CustomerSessionService customerSessionService;

	public CustomerSessionController(CustomerSessionService customerSessionService) {
		this.customerSessionService = customerSessionService;
	}

	@GetMapping("/tables/{tableToken}")
	public ApiResponse<CustomerTableResponse> getTable(@PathVariable String tableToken) {
		return ApiResponse.success(customerSessionService.getTable(tableToken));
	}

	/** 利用中・会計待ちのテーブルでは人数を送らなくてよいため、本文は省略できる */
	@PostMapping("/tables/{tableToken}/session")
	public ApiResponse<StartSessionResponse> startOrJoin(@PathVariable String tableToken,
			@RequestBody(required = false) StartSessionRequest request) {
		Integer guestCount = request == null ? null : request.guestCount();
		StartSessionResponse response = customerSessionService.startOrJoin(tableToken, guestCount);
		String message = response.result() == SessionStartResult.START ? "利用を開始しました" : "利用に参加しました";
		return ApiResponse.success(message, response);
	}

	/** 会計済み・強制クローズ済みなら SESSION_CLOSED（API 詳細仕様 4.3） */
	@GetMapping("/session")
	public ApiResponse<CustomerSessionResponse> getCurrentSession(
			@RequestHeader(value = CustomerSessionService.SESSION_TOKEN_HEADER, required = false) String sessionToken) {
		return ApiResponse.success(customerSessionService.getCurrentSession(sessionToken));
	}
}
