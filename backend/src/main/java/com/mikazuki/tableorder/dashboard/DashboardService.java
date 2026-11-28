package com.mikazuki.tableorder.dashboard;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.call.AdminStaffCallResponse;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * ダッシュボードのテーブル状況（US-12）と呼び出し履歴（US-15）。
 */
@Service
public class DashboardService {

	/** 呼び出し履歴の件数（API 詳細仕様 1.2） */
	static final int RECENT_CALL_LIMIT = 20;

	private final DashboardMapper dashboardMapper;

	public DashboardService(DashboardMapper dashboardMapper) {
		this.dashboardMapper = dashboardMapper;
	}

	// テーブル状況と呼び出し履歴を同じ時点の内容で返すため、1 つのトランザクションで読む
	@Transactional(readOnly = true)
	public DashboardResponse getDashboard() {
		List<DashboardTableResponse> tables = dashboardMapper.selectTables(null).stream()
				.map(DashboardService::toTableResponse)
				.toList();
		List<AdminStaffCallResponse> recentCalls = dashboardMapper.selectRecentCalls(RECENT_CALL_LIMIT).stream()
				.map(DashboardService::toCallResponse)
				.toList();
		return new DashboardResponse(tables, recentCalls);
	}

	/**
	 * 1 テーブル分の状況。WebSocket の TABLE_STATUS_CHANGED で送る。
	 * 呼び出し元のトランザクションの中で呼び、変更後の内容を読む。論理削除済みなら null
	 */
	public DashboardTableResponse getTable(long tableId) {
		return dashboardMapper.selectTables(tableId).stream()
				.map(DashboardService::toTableResponse)
				.findFirst()
				.orElse(null);
	}

	private static DashboardTableResponse toTableResponse(DashboardTableRow row) {
		boolean hasOpenSession = row.getSessionId() != null;
		boolean checkoutRequested = hasOpenSession && Boolean.TRUE.equals(row.getCheckoutRequested());
		return new DashboardTableResponse(row.getTableId(), row.getTableName(),
				TableDisplayStatus.of(hasOpenSession, checkoutRequested), row.getSessionId(), row.getGuestCount(),
				toOffsetDateTime(row.getStartedAt()), checkoutRequested, row.getTotalAmount(),
				row.getLastClosedSessionId());
	}

	private static AdminStaffCallResponse toCallResponse(RecentCallRow row) {
		return new AdminStaffCallResponse(row.getCallId(), row.getTableId(), row.getTableName(), row.getSessionId(),
				row.getCallType(), toOffsetDateTime(row.getCalledAt()));
	}

	private static OffsetDateTime toOffsetDateTime(LocalDateTime dateTime) {
		return dateTime == null ? null : dateTime.atZone(ClockConfig.ZONE_ID).toOffsetDateTime();
	}
}
