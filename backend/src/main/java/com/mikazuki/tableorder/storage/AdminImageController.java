package com.mikazuki.tableorder.storage;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.mikazuki.tableorder.common.ApiResponse;

/**
 * 店舗側の商品画像のアップロード（API 詳細仕様 5.23）。
 */
@RestController
@RequestMapping("/api/admin/images")
public class AdminImageController {

	private final AdminImageService adminImageService;

	public AdminImageController(AdminImageService adminImageService) {
		this.adminImageService = adminImageService;
	}

	// file が無いときも AdminImageService で VALIDATION_ERROR にするため、必須にしない
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<ImageUploadResponse> upload(@RequestParam(name = "file", required = false) MultipartFile file) {
		return ApiResponse.success("画像をアップロードしました", adminImageService.upload(file));
	}
}
