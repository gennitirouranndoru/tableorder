package com.mikazuki.tableorder.menu;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.mikazuki.tableorder.common.ApiResponse;

import jakarta.validation.Valid;

/**
 * 店舗側の商品管理（API 詳細仕様 5.17〜5.22）。
 */
@RestController
@RequestMapping("/api/admin/dishes")
public class AdminDishController {

	private final AdminDishService adminDishService;

	public AdminDishController(AdminDishService adminDishService) {
		this.adminDishService = adminDishService;
	}

	@GetMapping
	public ApiResponse<DishListResponse> getDishes(@RequestParam(required = false) Long categoryId) {
		return ApiResponse.success(adminDishService.getDishes(categoryId));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<DishResponse> addDish(@Valid @RequestBody AddDishRequest request) {
		return ApiResponse.success("商品を追加しました", adminDishService.addDish(request));
	}

	@PutMapping("/{dishId}")
	public ApiResponse<DishResponse> updateDish(@PathVariable long dishId,
			@Valid @RequestBody UpdateDishRequest request) {
		return ApiResponse.success("更新しました", adminDishService.updateDish(dishId, request));
	}

	@DeleteMapping("/{dishId}")
	public ApiResponse<Void> deleteDish(@PathVariable long dishId) {
		adminDishService.deleteDish(dishId);
		return ApiResponse.success("削除しました", null);
	}

	@PatchMapping("/{dishId}/visibility")
	public ApiResponse<DishVisibilityResponse> updateVisible(@PathVariable long dishId,
			@Valid @RequestBody UpdateDishVisibilityRequest request) {
		return ApiResponse.success("表示設定を更新しました", adminDishService.updateVisible(dishId, request.visible()));
	}

	@PatchMapping("/{dishId}/sold-out")
	public ApiResponse<DishSoldOutResponse> updateSoldOut(@PathVariable long dishId,
			@Valid @RequestBody UpdateDishSoldOutRequest request) {
		return ApiResponse.success("売り切れ設定を更新しました", adminDishService.updateSoldOut(dishId, request.soldOut()));
	}
}
