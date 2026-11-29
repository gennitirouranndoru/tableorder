package com.mikazuki.tableorder.table;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mikazuki.tableorder.common.BusinessException;
import com.mikazuki.tableorder.common.ErrorCode;
import com.mikazuki.tableorder.common.TokenGenerator;
import com.mikazuki.tableorder.common.ValidationErrorData;

/**
 * 店舗側のテーブル管理と QR コードの再発行（F-S-11、F-S-12、US-22〜US-24）。
 */
@Service
public class AdminDiningTableService {

	/** 論理削除されていないテーブル名の一意制約（V1__create_tables.sql） */
	private static final String ACTIVE_NAME_UNIQUE_KEY = "uk_dining_tables_active_name";

	/** 利用中のテーブルの QR コードを再発行しようとしたときの理由（削除のときは ErrorCode の既定のメッセージ） */
	private static final String REGENERATE_IN_USE_MESSAGE =
			"利用中のため QR コードを再発行できません。会計または強制クローズで利用を終了してから、もう一度お試しください";

	private final DiningTableMapper diningTableMapper;

	public AdminDiningTableService(DiningTableMapper diningTableMapper) {
		this.diningTableMapper = diningTableMapper;
	}

	/** テーブル一覧（API 詳細仕様 5.24） */
	@Transactional(readOnly = true)
	public DiningTableListResponse getTables() {
		return new DiningTableListResponse(
				diningTableMapper.selectAll().stream().map(DiningTableResponse::from).toList());
	}

	/** テーブルを追加し、テーブルトークンを発行する（API 詳細仕様 5.25、US-22 受け入れ条件 1） */
	@Transactional
	public DiningTableResponse addTable(String name) {
		DiningTableInsertParam param = new DiningTableInsertParam(name, TokenGenerator.generate());
		try {
			diningTableMapper.insert(param);
		} catch (DuplicateKeyException e) {
			throw toDuplicateNameError(e);
		}
		return DiningTableResponse.from(diningTableMapper.selectById(param.getTableId()));
	}

	/** テーブル名を更新する。テーブルトークンは変えない（API 詳細仕様 5.26） */
	@Transactional
	public DiningTableResponse updateTable(long tableId, String name) {
		int updated;
		try {
			updated = diningTableMapper.updateName(tableId, name);
		} catch (DuplicateKeyException e) {
			throw toDuplicateNameError(e);
		}
		if (updated == 0) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		return DiningTableResponse.from(diningTableMapper.selectById(tableId));
	}

	/**
	 * テーブルを論理削除する（API 詳細仕様 5.27、US-22 受け入れ条件 2）。
	 * テーブルの行をロックしてから利用中かを確かめる。利用開始もテーブルの行をロックするため（技術設計書 5.5）、
	 * 削除と同時に利用が始まっても、利用中のテーブルを削除しない
	 */
	@Transactional
	public void deleteTable(long tableId) {
		if (diningTableMapper.selectIdForUpdate(tableId) == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		if (diningTableMapper.existsOpenSession(tableId)) {
			throw new BusinessException(ErrorCode.TABLE_IN_USE);
		}
		diningTableMapper.delete(tableId);
	}

	/**
	 * テーブルトークンを再発行する。古い QR コードは無効になる（API 詳細仕様 5.28、US-24）。
	 * 利用中・会計待ちのテーブルは、会計または強制クローズで利用を終えてからでないと再発行できない。
	 * 削除と同じく、テーブルの行をロックしてから利用中かを確かめる（技術設計書 5.5）
	 */
	@Transactional
	public RegenerateTableTokenResponse regenerateToken(long tableId) {
		if (diningTableMapper.selectIdForUpdate(tableId) == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		if (diningTableMapper.existsOpenSession(tableId)) {
			throw new BusinessException(ErrorCode.TABLE_IN_USE, REGENERATE_IN_USE_MESSAGE, null);
		}
		diningTableMapper.updateToken(tableId, TokenGenerator.generate());
		return RegenerateTableTokenResponse.from(diningTableMapper.selectById(tableId));
	}

	// テーブル名の一意制約に反したときだけ入力エラーにする。
	// トークンの重複（128 ビットの乱数のため実際には起きない）は想定外のエラーとして扱う
	private static RuntimeException toDuplicateNameError(DuplicateKeyException e) {
		String detail = e.getMessage();
		if (detail == null || !detail.contains(ACTIVE_NAME_UNIQUE_KEY)) {
			return e;
		}
		return new BusinessException(ErrorCode.VALIDATION_ERROR, ErrorCode.VALIDATION_ERROR.getDefaultMessage(),
				ValidationErrorData.of("name", "同じ名前のテーブルがすでにあります"));
	}
}
