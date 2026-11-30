package com.mikazuki.tableorder.call;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;
import com.mikazuki.tableorder.session.CustomerSessionService;

/**
 * 顧客側の呼び出し（API 詳細仕様 4.11）。ヘッダー X-Session-Token で利用セッションを特定する。
 */
@RestController
@RequestMapping("/api/customer/calls")
public class CustomerStaffCallController {

	private final CustomerStaffCallService customerStaffCallService;

	public CustomerStaffCallController(CustomerStaffCallService customerStaffCallService) {
		this.customerStaffCallService = customerStaffCallService;
	}

	/** トークンが無いときは Service で UNAUTHORIZED にするため、ヘッダーは必須にしない */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<CustomerStaffCallResponse> createCall(
			@RequestHeader(value = CustomerSessionService.SESSION_TOKEN_HEADER, required = false) String sessionToken,
			@Valid @RequestBody CreateStaffCallRequest request) {
		return ApiResponse.success("店員が伺います",
				customerStaffCallService.createCall(sessionToken, request.callType()));
	}
}
