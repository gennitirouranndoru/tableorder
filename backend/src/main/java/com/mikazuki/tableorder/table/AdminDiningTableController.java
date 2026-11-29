package com.mikazuki.tableorder.table;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;

import jakarta.validation.Valid;

/**
 * 店舗側のテーブル管理（API 詳細仕様 5.24〜5.28）。
 */
@RestController
@RequestMapping("/api/admin/tables")
public class AdminDiningTableController {

	private final AdminDiningTableService adminDiningTableService;

	public AdminDiningTableController(AdminDiningTableService adminDiningTableService) {
		this.adminDiningTableService = adminDiningTableService;
	}

	@GetMapping
	public ApiResponse<DiningTableListResponse> getTables() {
		return ApiResponse.success(adminDiningTableService.getTables());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<DiningTableResponse> addTable(@Valid @RequestBody SaveDiningTableRequest request) {
		return ApiResponse.success("テーブルを追加しました", adminDiningTableService.addTable(request.name()));
	}

	@PutMapping("/{tableId}")
	public ApiResponse<DiningTableResponse> updateTable(@PathVariable long tableId,
			@Valid @RequestBody SaveDiningTableRequest request) {
		return ApiResponse.success("更新しました", adminDiningTableService.updateTable(tableId, request.name()));
	}

	@DeleteMapping("/{tableId}")
	public ApiResponse<Void> deleteTable(@PathVariable long tableId) {
		adminDiningTableService.deleteTable(tableId);
		return ApiResponse.success("削除しました", null);
	}

	@PostMapping("/{tableId}/regenerate-token")
	public ApiResponse<RegenerateTableTokenResponse> regenerateToken(@PathVariable long tableId) {
		return ApiResponse.success("QR コードを再発行しました", adminDiningTableService.regenerateToken(tableId));
	}
}
