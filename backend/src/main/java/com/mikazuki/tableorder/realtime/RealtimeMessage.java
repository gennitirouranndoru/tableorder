package com.mikazuki.tableorder.realtime;

/**
 * WebSocket で送るメッセージ（技術設計書 10.3）。{ "type": ..., "data": ... } の形になる。
 */
public record RealtimeMessage(RealtimeMessageType type, Object data) {
}
