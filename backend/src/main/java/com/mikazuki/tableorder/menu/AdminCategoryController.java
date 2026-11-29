package com.mikazuki.tableorder.menu;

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
 * 店舗側のカテゴリ管理（API 詳細仕様 5.12〜5.16）。
 */
@RestController
@RequestMapping("/api/admin/categories")
public class AdminCategoryController {

	private final AdminCategoryService adminCategoryService;

	public AdminCategoryController(AdminCategoryService adminCategoryService) {
		this.adminCategoryService = adminCategoryService;
	}

	@GetMapping
	public ApiResponse<CategoryListResponse> getCategories() {
		return ApiResponse.success(adminCategoryService.getCategories());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<CategoryResponse> addCategory(@Valid @RequestBody SaveCategoryRequest request) {
		return ApiResponse.success("カテゴリを追加しました", adminCategoryService.addCategory(request.name()));
	}

	// パスの固定部分が一致するため、/{categoryId} より優先される
	@PutMapping("/sort-order")
	public ApiResponse<CategoryListResponse> updateSortOrder(
			@Valid @RequestBody UpdateCategorySortOrderRequest request) {
		return ApiResponse.success("表示順を更新しました", adminCategoryService.updateSortOrder(request.categoryIds()));
	}

	@PutMapping("/{categoryId}")
	public ApiResponse<CategoryResponse> updateCategory(@PathVariable long categoryId,
			@Valid @RequestBody SaveCategoryRequest request) {
		return ApiResponse.success("更新しました", adminCategoryService.updateCategory(categoryId, request.name()));
	}

	@DeleteMapping("/{categoryId}")
	public ApiResponse<Void> deleteCategory(@PathVariable long categoryId) {
		adminCategoryService.deleteCategory(categoryId);
		return ApiResponse.success("削除しました", null);
	}
}
