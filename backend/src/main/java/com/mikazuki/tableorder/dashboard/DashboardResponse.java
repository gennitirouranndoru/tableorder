package com.mikazuki.tableorder.dashboard;

import java.util.List;

import com.mikazuki.tableorder.call.AdminStaffCallResponse;

/**
 * ダッシュボード取得 API の data（API 詳細仕様 5.5）。
 */
public record DashboardResponse(List<DashboardTableResponse> tables, List<AdminStaffCallResponse> recentCalls) {
}
