package com.mikazuki.tableorder.auth;

/**
 * ログイン・ログイン状態確認 API の data（API 詳細仕様 5.1、5.3）。
 */
public record LoginStatusResponse(boolean loggedIn) {
}
