package com.mikazuki.tableorder.auth;

import java.time.OffsetDateTime;

/**
 * LOGIN_LOCKED の data（API 詳細仕様 1.3）。
 */
public record LoginLockedData(OffsetDateTime lockedUntil) {
}
