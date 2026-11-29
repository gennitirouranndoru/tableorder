package com.mikazuki.tableorder.order;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;

import jakarta.validation.Valid;

/**
 * 店舗側の注文一覧と注文明細の取消（API 詳細仕様 5.6、5.7）。
 */
@RestController
@RequestMapping("/api/admin")
public class AdminOrderController {

	private final OrderService orderService;

	public AdminOrderController(OrderService orderService) {
		this.orderService = orderService;
	}

	// date の形式違いは GlobalExceptionHandler が VALIDATION_ERROR にする
	@GetMapping("/orders")
	public ApiResponse<AdminOrderListResponse> getOrders(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		return ApiResponse.success(orderService.getOrders(date));
	}

	@PostMapping("/order-items/{orderItemId}/cancel")
	public ApiResponse<CancelOrderItemResponse> cancelOrderItem(@PathVariable long orderItemId,
			@Valid @RequestBody CancelOrderItemRequest request) {
		return ApiResponse.success("注文を取り消しました",
				orderService.cancelOrderItem(orderItemId, request.quantity()));
	}
}
