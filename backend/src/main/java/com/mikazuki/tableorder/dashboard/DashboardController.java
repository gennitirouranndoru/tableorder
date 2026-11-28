package com.mikazuki.tableorder.dashboard;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;

/**
 * ダッシュボード（API 詳細仕様 5.5）。
 */
@RestController
@RequestMapping("/api/admin/dashboard")
public class DashboardController {

	private final DashboardService dashboardService;

	public DashboardController(DashboardService dashboardService) {
		this.dashboardService = dashboardService;
	}

	@GetMapping
	public ApiResponse<DashboardResponse> getDashboard() {
		return ApiResponse.success(dashboardService.getDashboard());
	}
}
