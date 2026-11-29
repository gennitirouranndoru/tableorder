package com.mikazuki.tableorder.storage;

/**
 * 商品画像の保存先（技術設計書 5.1）。現在はローカルのディレクトリに保存する。
 * S3 に切り替えるときは、このインターフェースの実装を追加する。
 */
public interface ImageStorage {

	/** 画像を保存し、顧客・店舗の画面から参照するパス（/images/ で始まる）を返す */
	String save(byte[] content, ImageType type);
}
