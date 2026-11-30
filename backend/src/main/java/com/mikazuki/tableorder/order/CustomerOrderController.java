package com.mikazuki.tableorder.order;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;
import com.mikazuki.tableorder.session.CustomerSessionService;

/**
 * 顧客側の注文（API 詳細仕様 4.9）。ヘッダー X-Session-Token で利用セッションを特定する。
 */
@RestController
@RequestMapping("/api/customer/orders")
public class CustomerOrderController {

	private final CustomerOrderService customerOrderService;

	public CustomerOrderController(CustomerOrderService customerOrderService) {
		this.customerOrderService = customerOrderService;
	}

	/** ボディは無い。トークンが無いときは Service で UNAUTHORIZED にするため、ヘッダーは必須にしない */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PlaceOrderResponse> placeOrder(
			@RequestHeader(value = CustomerSessionService.SESSION_TOKEN_HEADER, required = false) String sessionToken) {
		return ApiResponse.success("ご注文を承りました", customerOrderService.placeOrder(sessionToken));
	}

	/** 注文履歴（API 詳細仕様 4.10）。このセッションの注文だけを注文時刻の昇順で返す */
	@GetMapping
	public ApiResponse<OrderHistoryResponse> getOrderHistory(
			@RequestHeader(value = CustomerSessionService.SESSION_TOKEN_HEADER, required = false) String sessionToken) {
		return ApiResponse.success(customerOrderService.getOrderHistory(sessionToken));
	}
}
