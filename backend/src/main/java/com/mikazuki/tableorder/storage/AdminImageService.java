package com.mikazuki.tableorder.storage;

import java.io.IOException;
import java.io.UncheckedIOException;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.ValidationErrorData;

/**
 * 商品画像のアップロード（API 詳細仕様 5.23、F-S-10）。
 * 形式と大きさを確かめてから保存する。商品への設定は商品の追加・更新 API で行う。
 */
@Service
public class AdminImageService {

	/** 画像の上限（API 詳細仕様 1.2） */
	public static final long MAX_IMAGE_BYTES = 2L * 1024 * 1024;

	static final String FIELD = "file";
	static final String SIZE_MESSAGE = "画像は 2MB 以下にしてください";

	private final ImageStorage imageStorage;

	public AdminImageService(ImageStorage imageStorage) {
		this.imageStorage = imageStorage;
	}

	public ImageUploadResponse upload(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw validationError("画像を選択してください");
		}
		if (file.getSize() > MAX_IMAGE_BYTES) {
			throw validationError(SIZE_MESSAGE);
		}
		byte[] content;
		try {
			content = file.getBytes();
		} catch (IOException e) {
			throw new UncheckedIOException("アップロードされた画像を読み込めませんでした", e);
		}
		ImageType type = ImageType.detect(content);
		if (type == null) {
			throw validationError("JPEG、PNG、WebP の画像を選択してください");
		}
		return new ImageUploadResponse(imageStorage.save(content, type));
	}

	private static BusinessException validationError(String message) {
		return new BusinessException(ErrorCode.VALIDATION_ERROR, ErrorCode.VALIDATION_ERROR.getDefaultMessage(),
				ValidationErrorData.of(FIELD, message));
	}
}
