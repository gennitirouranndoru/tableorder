package com.mikazuki.tableorder.common;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * URL に露出するトークン（テーブルトークン、セッショントークン）の生成（技術設計書 7.1）。
 * 128 ビットの乱数を Base64URL（パディングなし）で表した 22 文字。
 */
public final class TokenGenerator {

	private static final int TOKEN_BYTES = 16;
	private static final SecureRandom RANDOM = new SecureRandom();
	private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

	private TokenGenerator() {
	}

	public static String generate() {
		byte[] bytes = new byte[TOKEN_BYTES];
		RANDOM.nextBytes(bytes);
		return ENCODER.encodeToString(bytes);
	}
}
