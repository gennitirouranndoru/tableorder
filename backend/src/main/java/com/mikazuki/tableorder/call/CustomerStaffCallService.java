package com.mikazuki.tableorder.call;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.dashboard.DashboardService;
import com.mikazuki.tableorder.dashboard.DashboardTableResponse;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.session.CustomerSessionService;
import com.mikazuki.tableorder.session.TableSession;
import com.mikazuki.tableorder.session.TableSessionMapper;

/**
 * 顧客側の呼び出し（F-C-08、US-08）。
 */
@Service
public class CustomerStaffCallService {

	/** 同じ種別の呼び出しの再送間隔（秒）。この秒数以内の再送は受け付けない（US-08 受け入れ条件 3） */
	public static final long RESEND_INTERVAL_SECONDS = 30;

	private final StaffCallMapper staffCallMapper;
	private final TableSessionMapper tableSessionMapper;
	private final CustomerSessionService customerSessionService;
	private final DashboardService dashboardService;
	private final RealtimePublisher realtimePublisher;
	private final Clock clock;

	public CustomerStaffCallService(StaffCallMapper staffCallMapper, TableSessionMapper tableSessionMapper,
			CustomerSessionService customerSessionService, DashboardService dashboardService,
			RealtimePublisher realtimePublisher, Clock clock) {
		this.staffCallMapper = staffCallMapper;
		this.tableSessionMapper = tableSessionMapper;
		this.customerSessionService = customerSessionService;
		this.dashboardService = dashboardService;
		this.realtimePublisher = realtimePublisher;
		this.clock = clock;
	}

	/**
	 * 店員を呼び出す（API 詳細仕様 4.11）。
	 * 利用セッションの行をロックしてから直前の呼び出しを確かめ、複数の端末で同時に押しても
	 * 再送間隔内に同じ種別の呼び出しが 2 件できないようにする。
	 * 再送間隔は利用セッション単位で判定し、会計後に始めた新しい利用は前の利用の呼び出しに妨げられない
	 */
	@Transactional
	public CustomerStaffCallResponse createCall(String sessionToken, StaffCallType callType) {
		TableSession session = customerSessionService.lockOpenSession(sessionToken);

		// DB の DATETIME は秒までのため、比較と返す値も秒にそろえる
		LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		LocalDateTime latestCalledAt = staffCallMapper.selectLatestCalledAt(session.getId(), callType);
		if (latestCalledAt != null && !latestCalledAt.isBefore(now.minusSeconds(RESEND_INTERVAL_SECONDS))) {
			throw new BusinessException(ErrorCode.CALL_TOO_FREQUENT);
		}

		StaffCall call = new StaffCall();
		call.setSessionId(session.getId());
		call.setCallType(callType);
		call.setCalledAt(now);
		staffCallMapper.insert(call);

		// 「お会計」はテーブルを会計待ちにする（US-08 受け入れ条件 4）
		boolean statusChanged = callType == StaffCallType.CHECKOUT
				&& tableSessionMapper.markCheckoutRequested(session.getId()) > 0;

		OffsetDateTime calledAt = now.atZone(ClockConfig.ZONE_ID).toOffsetDateTime();
		publish(session, call.getId(), callType, calledAt, statusChanged);
		return new CustomerStaffCallResponse(call.getId(), callType, calledAt);
	}

	// 送信はすべてコミット後（技術設計書 10.3）
	private void publish(TableSession session, long callId, StaffCallType callType, OffsetDateTime calledAt,
			boolean statusChanged) {
		DashboardTableResponse table = dashboardService.getTable(session.getTableId());
		if (table == null) {
			return;
		}
		realtimePublisher.sendToAdmin(RealtimeMessageType.CALL_CREATED, new AdminStaffCallResponse(callId,
				table.tableId(), table.tableName(), session.getId(), callType, calledAt));
		if (statusChanged) {
			realtimePublisher.sendToAdmin(RealtimeMessageType.TABLE_STATUS_CHANGED, table);
		}
	}
}
