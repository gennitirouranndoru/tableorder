package com.mikazuki.tableorder.realtime;

/**
 * WebSocket の接続先とトピック（技術設計書 10 章、用語集 8）。
 */
public final class RealtimeTopics {

	/** STOMP over WebSocket の接続先 */
	public static final String ENDPOINT = "/ws";
	/** 配信先の接頭辞 */
	public static final String TOPIC_PREFIX = "/topic";
	/** 店舗向けトピック */
	public static final String ADMIN = TOPIC_PREFIX + "/admin";
	/** セッション向けトピックの接頭辞。後ろにセッショントークンを付ける */
	public static final String SESSION_PREFIX = TOPIC_PREFIX + "/sessions/";

	private RealtimeTopics() {
	}
}
