package com.mikazuki.tableorder.session;

import java.time.LocalDateTime;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TableSessionMapper {

	/** 利用セッションの行をロックして取得する（技術設計書 5.5）。無ければ null */
	TableSession selectByIdForUpdate(@Param("sessionId") long sessionId);

	/** セッショントークンで利用セッションの行をロックして取得する。無ければ null */
	TableSession selectByTokenForUpdate(@Param("sessionToken") String sessionToken);

	/** セッショントークンで利用セッションをロックせずに取得する。無ければ null */
	TableSession selectByToken(@Param("sessionToken") String sessionToken);

	/** 利用セッションのテーブル ID をロックせずに取得する。無ければ null */
	Long selectTableIdById(@Param("sessionId") long sessionId);

	/** 利用セッションの明細（注文を除く）。無ければ null */
	SessionDetailRow selectDetailById(@Param("sessionId") long sessionId);

	/** OPEN の利用セッションを終了する（PAID または FORCE_CLOSED にする）。更新した行数を返す */
	int close(@Param("sessionId") long sessionId, @Param("status") TableSessionStatus status,
			@Param("closedAt") LocalDateTime closedAt);

	/**
	 * テーブルの行をロックし、論理削除済みかを返す。テーブルが無ければ null。
	 * 利用セッションの開始と同じ行をロックし、再開と新しい利用の開始が同時に行われないようにする
	 */
	Boolean selectTableDeletedForUpdate(@Param("tableId") long tableId);

	/** テーブルで OPEN の利用セッションの ID をロックして取得する。無ければ null */
	Long selectOpenSessionIdForUpdate(@Param("tableId") long tableId);

	/** テーブルで最後に終了した利用セッションの ID をロックして取得する。無ければ null */
	Long selectLastClosedSessionIdForUpdate(@Param("tableId") long tableId);

	/** 終了済みの利用セッションを OPEN に戻し、会計待ちを解除する。更新した行数を返す */
	int reopen(@Param("sessionId") long sessionId);

	/** OPEN の利用セッションを開始する。採番した ID を param.sessionId に設定する */
	int insert(TableSessionInsertParam param);

	/** 会計待ちを解除する（追加注文で利用中に戻す。US-06） */
	int clearCheckoutRequested(@Param("sessionId") long sessionId);

	/**
	 * 会計待ちにする（「お会計」の呼び出し。US-08）。
	 * すでに会計待ちなら更新せず 0 を返す。テーブルの状態が変わったときだけ店舗に通知するために使う
	 */
	int markCheckoutRequested(@Param("sessionId") long sessionId);

	/** 顧客向けセッション（API 詳細仕様 2.1）の項目を取得する。無ければ null */
	CustomerSessionRow selectCustomerSessionById(@Param("sessionId") long sessionId);
}
