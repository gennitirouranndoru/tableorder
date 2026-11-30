package com.mikazuki.tableorder.menu;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;

/**
 * 顧客側のメニュー取得（API 詳細仕様 4.4）。認証不要。
 */
@RestController
@RequestMapping("/api/customer/menu")
public class CustomerMenuController {

	private final CustomerMenuService customerMenuService;

	public CustomerMenuController(CustomerMenuService customerMenuService) {
		this.customerMenuService = customerMenuService;
	}

	@GetMapping
	public ApiResponse<MenuResponse> getMenu() {
		return ApiResponse.success(customerMenuService.getMenu());
	}
}
