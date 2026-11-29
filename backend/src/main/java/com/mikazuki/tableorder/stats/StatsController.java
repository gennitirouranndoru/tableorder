package com.mikazuki.tableorder.stats;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;

/**
 * 売上統計（API 詳細仕様 5.29〜5.31）。
 */
@RestController
@RequestMapping("/api/admin/stats")
public class StatsController {

	private final StatsService statsService;

	public StatsController(StatsService statsService) {
		this.statsService = statsService;
	}

	// from / to の形式違いは GlobalExceptionHandler が VALIDATION_ERROR にする。
	// 未指定は StatsPeriod が VALIDATION_ERROR にする（必須指定にすると 500 になるため required = false とする）
	@GetMapping("/summary")
	public ApiResponse<SalesSummaryResponse> getSummary(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return ApiResponse.success(statsService.getSummary(StatsPeriod.of(from, to)));
	}

	@GetMapping("/popular-dishes")
	public ApiResponse<PopularDishesResponse> getPopularDishes(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return ApiResponse.success(statsService.getPopularDishes(StatsPeriod.of(from, to)));
	}

	@GetMapping("/hourly")
	public ApiResponse<HourlySalesResponse> getHourlySales(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return ApiResponse.success(statsService.getHourlySales(StatsPeriod.of(from, to)));
	}
}
