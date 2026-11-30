package com.mikazuki.tableorder.session;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.TokenGenerator;
import com.mikazuki.tableorder.common.ValidationErrorData;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.dashboard.DashboardService;
import com.mikazuki.tableorder.dashboard.DashboardTableResponse;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.table.DiningTableMapper;
import com.mikazuki.tableorder.table.DiningTableRow;
import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * 顧客側の利用セッションの開始と参加（F-C-01、F-C-02、US-01、US-02）。
 */
@Service
public class CustomerSessionService {

	/** 顧客 API でセッショントークンを付けるヘッダー（技術設計書 8.2） */
	public static final String SESSION_TOKEN_HEADER = "X-Session-Token";

	private static final String GUEST_COUNT_FIELD = "guestCount";
	/** 顧客はログインしないため、UNAUTHORIZED の既定メッセージ（ログインしてください）は使わない */
	private static final String NO_SESSION_MESSAGE = "テーブルの QR コードを読み取ってからご利用ください";

	private final DiningTableMapper diningTableMapper;
	private final TableSessionMapper tableSessionMapper;
	private final DashboardService dashboardService;
	private final RealtimePublisher realtimePublisher;
	private final Clock clock;

	public CustomerSessionService(DiningTableMapper diningTableMapper, TableSessionMapper tableSessionMapper,
			DashboardService dashboardService, RealtimePublisher realtimePublisher, Clock clock) {
		this.diningTableMapper = diningTableMapper;
		this.tableSessionMapper = tableSessionMapper;
		this.dashboardService = dashboardService;
		this.realtimePublisher = realtimePublisher;
		this.clock = clock;
	}

	/** テーブル名と表示状態（API 詳細仕様 4.1）。トークンが存在しない、または削除・再発行で無効なら INVALID_TABLE_TOKEN */
	@Transactional(readOnly = true)
	public CustomerTableResponse getTable(String tableToken) {
		DiningTableRow row = diningTableMapper.selectByToken(tableToken);
		if (row == null) {
			throw new BusinessException(ErrorCode.INVALID_TABLE_TOKEN);
		}
		TableDisplayStatus displayStatus = TableDisplayStatus.of(row.isHasOpenSession(),
				Boolean.TRUE.equals(row.getCheckoutRequested()));
		return new CustomerTableResponse(row.getTableName(), displayStatus);
	}

	/**
	 * 空席なら人数を指定して利用を開始し、利用中・会計待ちなら既存のセッションに参加する（API 詳細仕様 4.2）。
	 * テーブルの行をロックしてから OPEN のセッションを確かめ、同時に開始しても OPEN が 2 つにならないようにする。
	 * ロックの順序（テーブル → 利用セッション）は会計・強制クローズ・再開と同じ（技術設計書 5.5）
	 */
	@Transactional
	public StartSessionResponse startOrJoin(String tableToken, Integer guestCount) {
		Long tableId = diningTableMapper.selectIdByTokenForUpdate(tableToken);
		if (tableId == null) {
			throw new BusinessException(ErrorCode.INVALID_TABLE_TOKEN);
		}

		Long openSessionId = tableSessionMapper.selectOpenSessionIdForUpdate(tableId);
		if (openSessionId != null) {
			// 参加では人数を使わない（範囲外の値が送られても無視する）
			return toResponse(tableSessionMapper.selectCustomerSessionById(openSessionId), SessionStartResult.JOIN);
		}

		validateGuestCount(guestCount);
		// DB の DATETIME は秒までのため、返す値も秒にそろえる
		LocalDateTime startedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		TableSessionInsertParam param = new TableSessionInsertParam(TokenGenerator.generate(), tableId, guestCount,
				startedAt);
		// テーブルをロックしているため、OPEN の一意制約（uk_table_sessions_open_table_id）には通常かからない
		tableSessionMapper.insert(param);

		// 店舗側のテーブル状況を「利用中」にする（US-01 受け入れ条件 2）。送信はコミット後
		DashboardTableResponse table = dashboardService.getTable(tableId);
		if (table != null) {
			realtimePublisher.sendToAdmin(RealtimeMessageType.TABLE_STATUS_CHANGED, table);
		}
		return toResponse(tableSessionMapper.selectCustomerSessionById(param.getSessionId()),
				SessionStartResult.START);
	}

	/**
	 * 現在の利用セッション（API 詳細仕様 4.3、F-C-09）。顧客の端末が、利用を続けられるかを確かめるために使う。
	 * 会計済み・強制クローズ済みなら SESSION_CLOSED（利用終了画面を表示する）。再開されたセッションは OPEN に戻るため取得できる
	 */
	@Transactional(readOnly = true)
	public CustomerSessionResponse getCurrentSession(String sessionToken) {
		TableSession session = getOpenSession(sessionToken);
		CustomerSessionRow row = tableSessionMapper.selectCustomerSessionById(session.getId());
		TableDisplayStatus displayStatus = TableDisplayStatus.of(true, row.isCheckoutRequested());
		return new CustomerSessionResponse(row.getSessionToken(), row.getTableName(), row.getGuestCount(),
				displayStatus, row.isCheckoutRequested(),
				row.getStartedAt().atZone(ClockConfig.ZONE_ID).toOffsetDateTime());
	}

	/**
	 * セッショントークンの利用セッションをロックし、OPEN であることを確かめる（API 詳細仕様 1.1）。
	 * トークンが無い、または存在しなければ UNAUTHORIZED、OPEN でなければ SESSION_CLOSED。
	 * 呼び出し元のトランザクションの中で使う。カートの変更と注文確定は同じ行をロックして順番に処理する（技術設計書 5.5）
	 */
	public TableSession lockOpenSession(String sessionToken) {
		requireToken(sessionToken);
		return requireOpen(tableSessionMapper.selectByTokenForUpdate(sessionToken));
	}

	/**
	 * セッショントークンの利用セッションをロックせずに取得し、OPEN であることを確かめる。
	 * 読み取りだけの顧客 API で使う。エラーは lockOpenSession と同じ
	 */
	public TableSession getOpenSession(String sessionToken) {
		requireToken(sessionToken);
		return requireOpen(tableSessionMapper.selectByToken(sessionToken));
	}

	private static void requireToken(String sessionToken) {
		if (sessionToken == null || sessionToken.isBlank()) {
			throw new BusinessException(ErrorCode.UNAUTHORIZED, NO_SESSION_MESSAGE, null);
		}
	}

	private static TableSession requireOpen(TableSession session) {
		if (session == null) {
			throw new BusinessException(ErrorCode.UNAUTHORIZED, NO_SESSION_MESSAGE, null);
		}
		if (session.getStatus() != TableSessionStatus.OPEN) {
			throw new BusinessException(ErrorCode.SESSION_CLOSED);
		}
		return session;
	}

	private static void validateGuestCount(Integer guestCount) {
		if (guestCount == null) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR,
					ValidationErrorData.of(GUEST_COUNT_FIELD, "人数を選択してください"));
		}
		if (guestCount < StartSessionRequest.MIN_GUEST_COUNT || guestCount > StartSessionRequest.MAX_GUEST_COUNT) {
			throw new BusinessException(ErrorCode.VALIDATION_ERROR, ValidationErrorData.of(GUEST_COUNT_FIELD,
					"人数は " + StartSessionRequest.MIN_GUEST_COUNT + "〜" + StartSessionRequest.MAX_GUEST_COUNT
							+ " 名にしてください"));
		}
	}

	private static StartSessionResponse toResponse(CustomerSessionRow row, SessionStartResult result) {
		TableDisplayStatus displayStatus = TableDisplayStatus.of(true, row.isCheckoutRequested());
		return new StartSessionResponse(row.getSessionToken(), row.getTableName(), row.getGuestCount(),
				displayStatus, row.isCheckoutRequested(),
				row.getStartedAt().atZone(ClockConfig.ZONE_ID).toOffsetDateTime(), result);
	}
}
