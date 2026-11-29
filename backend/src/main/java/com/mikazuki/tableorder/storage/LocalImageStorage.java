package com.mikazuki.tableorder.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 商品画像をローカルのディレクトリ（app.storage.local-dir）に保存する。
 * 保存したファイルは /images/** で配信する（WebMvcConfig）。
 * ファイル名は UUID で作り、アップロードされたファイル名は使わない。
 */
@Component
public class LocalImageStorage implements ImageStorage {

	public static final String URL_PREFIX = "/images/";
	private static final String DISH_FOLDER = "dishes";

	private final Path rootDirectory;

	public LocalImageStorage(@Value("${app.storage.local-dir}") String localDir) {
		this.rootDirectory = Path.of(localDir).toAbsolutePath().normalize();
	}

	/** 配信するディレクトリ */
	public Path getRootDirectory() {
		return rootDirectory;
	}

	@Override
	public String save(byte[] content, ImageType type) {
		String fileName = UUID.randomUUID() + "." + type.getExtension();
		Path directory = rootDirectory.resolve(DISH_FOLDER);
		try {
			Files.createDirectories(directory);
			Files.write(directory.resolve(fileName), content);
		} catch (IOException e) {
			throw new UncheckedIOException("商品画像を保存できませんでした", e);
		}
		return URL_PREFIX + DISH_FOLDER + "/" + fileName;
	}
}
