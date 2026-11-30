package com.mikazuki.tableorder.call;

import java.time.OffsetDateTime;

/**
 * 顧客向けの呼び出し（API 詳細仕様 2.7）。店舗向けからテーブルとセッションの項目を除いたもの。
 */
public record CustomerStaffCallResponse(long callId, StaffCallType callType, OffsetDateTime calledAt) {
}
