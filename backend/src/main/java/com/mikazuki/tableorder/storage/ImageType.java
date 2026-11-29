package com.mikazuki.tableorder.storage;

import java.util.Arrays;

/**
 * 受け付ける商品画像の形式（API 詳細仕様 1.2）。
 * 形式はファイルの先頭のバイト列で判定し、送られた Content-Type やファイル名は信用しない。
 */
public enum ImageType {

	JPEG("jpg", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF }),
	PNG("png", new byte[] { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' }),
	// RIFF 形式。先頭が "RIFF"、8 バイト目から "WEBP"
	WEBP("webp", new byte[] { 'R', 'I', 'F', 'F' });

	private static final byte[] WEBP_MARK = { 'W', 'E', 'B', 'P' };
	private static final int WEBP_MARK_OFFSET = 8;

	private final String extension;
	private final byte[] signature;

	ImageType(String extension, byte[] signature) {
		this.extension = extension;
		this.signature = signature;
	}

	public String getExtension() {
		return extension;
	}

	/** 受け付ける形式ならその種類を、そうでなければ null を返す */
	public static ImageType detect(byte[] content) {
		for (ImageType type : values()) {
			if (startsWith(content, 0, type.signature)
					&& (type != WEBP || startsWith(content, WEBP_MARK_OFFSET, WEBP_MARK))) {
				return type;
			}
		}
		return null;
	}

	private static boolean startsWith(byte[] content, int offset, byte[] prefix) {
		return content.length >= offset + prefix.length
				&& Arrays.equals(content, offset, offset + prefix.length, prefix, 0, prefix.length);
	}
}
