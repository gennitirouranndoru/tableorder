package com.mikazuki.tableorder.session;

import java.time.OffsetDateTime;

/**
 * 会計済みにする・強制クローズする API の data（API 詳細仕様 5.9、5.10）。
 *
 * @param status PAID または FORCE_CLOSED
 */
public record CloseSessionResponse(long sessionId, TableSessionStatus status, OffsetDateTime closedAt) {
}
