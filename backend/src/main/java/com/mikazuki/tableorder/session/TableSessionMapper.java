package com.mikazuki.tableorder.session;

import java.time.LocalDateTime;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TableSessionMapper {

	/** 利用セッションの行をロックして取得する（技術設計書 5.5）。無ければ null */
	TableSession selectByIdForUpdate(@Param("sessionId") long sessionId);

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
}
