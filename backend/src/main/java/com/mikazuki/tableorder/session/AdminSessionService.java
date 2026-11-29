package com.mikazuki.tableorder.session;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.TaxCalculator;
import com.mikazuki.tableorder.config.ClockConfig;
import com.mikazuki.tableorder.dashboard.DashboardService;
import com.mikazuki.tableorder.dashboard.DashboardTableResponse;
import com.mikazuki.tableorder.order.OrderItemResponse;
import com.mikazuki.tableorder.order.OrderResponse;
import com.mikazuki.tableorder.order.OrderService;
import com.mikazuki.tableorder.realtime.RealtimeMessageType;
import com.mikazuki.tableorder.realtime.RealtimePublisher;
import com.mikazuki.tableorder.table.TableDisplayStatus;

/**
 * 店舗側のテーブル詳細・会計画面（SC-S-04）で使う利用セッションの操作。
 */
@Service
public class AdminSessionService {

	private final TableSessionMapper tableSessionMapper;
	private final OrderService orderService;
	private final DashboardService dashboardService;
	private final RealtimePublisher realtimePublisher;
	private final Clock clock;
	private final String storeName;

	public AdminSessionService(TableSessionMapper tableSessionMapper, OrderService orderService,
			DashboardService dashboardService, RealtimePublisher realtimePublisher, Clock clock,
			@Value("${app.store-name}") String storeName) {
		this.tableSessionMapper = tableSessionMapper;
		this.orderService = orderService;
		this.dashboardService = dashboardService;
		this.realtimePublisher = realtimePublisher;
		this.clock = clock;
		this.storeName = storeName;
	}

	/**
	 * 利用セッションの明細（API 詳細仕様 5.8）。終了済みのセッションも取得できる。
	 * セッションの状態と注文・合計金額を同じ時点の内容で返すため、1 つのトランザクションで読む
	 */
	@Transactional(readOnly = true)
	public SessionDetailResponse getSessionDetail(long sessionId) {
		SessionDetailRow row = tableSessionMapper.selectDetailById(sessionId);
		if (row == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}

		List<OrderResponse> orders = orderService.getSessionOrders(sessionId);
		int totalAmount = orders.stream()
				.flatMap(order -> order.items().stream())
				.mapToInt(OrderItemResponse::amount)
				.sum();

		boolean hasOpenSession = row.getOpenSessionId() != null;
		TableDisplayStatus displayStatus = TableDisplayStatus.of(hasOpenSession,
				hasOpenSession && Boolean.TRUE.equals(row.getOpenSessionCheckoutRequested()));
		// 論理削除したテーブルのセッションは再開できない（API 詳細仕様 5.11）
		boolean canReopen = row.getStatus() != TableSessionStatus.OPEN
				&& Long.valueOf(row.getSessionId()).equals(row.getLastClosedSessionId())
				&& !hasOpenSession
				&& !row.isTableDeleted();

		return new SessionDetailResponse(row.getSessionId(), row.getTableId(), row.getTableName(), storeName,
				row.getGuestCount(), row.getStatus(), displayStatus, row.isCheckoutRequested(),
				toOffsetDateTime(row.getStartedAt()), toOffsetDateTime(row.getClosedAt()), orders, totalAmount,
				TaxCalculator.taxAmount(totalAmount), canReopen);
	}

	/** 会計済みにする（API 詳細仕様 5.9、US-16） */
	@Transactional
	public CloseSessionResponse checkout(long sessionId) {
		return close(sessionId, TableSessionStatus.PAID);
	}

	/** 会計せずに強制クローズする（API 詳細仕様 5.10、US-17） */
	@Transactional
	public CloseSessionResponse forceClose(long sessionId) {
		return close(sessionId, TableSessionStatus.FORCE_CLOSED);
	}

	/**
	 * 利用セッションを終了する。行をロックしてから状態を検証し、会計・強制クローズ・取消・注文確定が
	 * 同時に行われても矛盾しないようにする（技術設計書 5.5）。
	 * 再開と同じく、テーブルの行を先にロックしてから利用セッションの行をロックする。
	 * 順序が逆だと、OPEN の一意制約の索引をロックした再開とお互いに待ち合い、デッドロックになる。
	 * カートは消さない。再開したときに元のカートに戻すため（US-09 受け入れ条件 3）
	 */
	private CloseSessionResponse close(long sessionId, TableSessionStatus status) {
		Long tableId = tableSessionMapper.selectTableIdById(sessionId);
		if (tableId == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		tableSessionMapper.selectTableDeletedForUpdate(tableId);

		TableSession session = tableSessionMapper.selectByIdForUpdate(sessionId);
		if (session == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		if (session.getStatus() != TableSessionStatus.OPEN) {
			throw new BusinessException(ErrorCode.ALREADY_CLOSED);
		}

		// DB の DATETIME は秒までのため、返す値も秒にそろえる
		LocalDateTime closedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		tableSessionMapper.close(sessionId, status, closedAt);

		// 顧客端末は利用終了画面へ、店舗側はテーブルを空席にする（技術設計書 10.3）。送信はコミット後
		realtimePublisher.sendToSession(session.getSessionToken(), RealtimeMessageType.SESSION_CLOSED, null);
		DashboardTableResponse table = dashboardService.getTable(session.getTableId());
		if (table != null) {
			realtimePublisher.sendToAdmin(RealtimeMessageType.TABLE_STATUS_CHANGED, table);
		}
		return new CloseSessionResponse(sessionId, status, toOffsetDateTime(closedAt));
	}

	/**
	 * テーブルで最後に終了した利用セッションを再開する（API 詳細仕様 5.11、US-18）。
	 * テーブルの行をロックしてから検証し、新しい利用の開始と同時に行われても OPEN が 2 つにならないようにする
	 * （技術設計書 5.5）。人数・開始日時・注文・カートは元のまま戻り、会計待ちは解除する
	 */
	@Transactional
	public ReopenSessionResponse reopenLastSession(long tableId) {
		Boolean tableDeleted = tableSessionMapper.selectTableDeletedForUpdate(tableId);
		if (tableDeleted == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		if (tableDeleted) {
			throw new BusinessException(ErrorCode.REOPEN_NOT_ALLOWED, "削除したテーブルの利用は再開できません", null);
		}
		if (tableSessionMapper.selectOpenSessionIdForUpdate(tableId) != null) {
			throw new BusinessException(ErrorCode.REOPEN_NOT_ALLOWED,
					"このテーブルは利用中のため、直前の利用は再開できません", null);
		}
		Long sessionId = tableSessionMapper.selectLastClosedSessionIdForUpdate(tableId);
		if (sessionId == null) {
			throw new BusinessException(ErrorCode.REOPEN_NOT_ALLOWED, "このテーブルには再開できる利用がありません", null);
		}

		try {
			tableSessionMapper.reopen(sessionId);
		} catch (DuplicateKeyException e) {
			// テーブルをロックしているため通常は起きない。一意制約が最後の防御になる
			throw new BusinessException(ErrorCode.REOPEN_NOT_ALLOWED,
					"このテーブルは利用中のため、直前の利用は再開できません", null);
		}

		SessionDetailRow row = tableSessionMapper.selectDetailById(sessionId);
		// 店舗側はテーブルを利用中にする。顧客端末は画面の再読み込みで元の画面に戻る（US-09 受け入れ条件 3）。送信はコミット後
		DashboardTableResponse table = dashboardService.getTable(tableId);
		if (table != null) {
			realtimePublisher.sendToAdmin(RealtimeMessageType.TABLE_STATUS_CHANGED, table);
		}
		return new ReopenSessionResponse(row.getSessionId(), row.getTableId(), row.getTableName(),
				row.getGuestCount(), row.getStatus(), row.isCheckoutRequested(), toOffsetDateTime(row.getStartedAt()),
				toOffsetDateTime(row.getClosedAt()));
	}

	private static OffsetDateTime toOffsetDateTime(LocalDateTime dateTime) {
		return dateTime == null ? null : dateTime.atZone(ClockConfig.ZONE_ID).toOffsetDateTime();
	}
}
