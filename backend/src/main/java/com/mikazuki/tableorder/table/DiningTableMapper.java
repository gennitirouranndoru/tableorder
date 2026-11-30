package com.mikazuki.tableorder.table;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DiningTableMapper {

	/** 論理削除されていないテーブルをテーブル名の順に取得する */
	List<DiningTableRow> selectAll();

	/** 論理削除されていないテーブルを 1 件取得する。無ければ null */
	DiningTableRow selectById(@Param("tableId") long tableId);

	/** テーブルトークンで論理削除されていないテーブルを 1 件取得する。無ければ null */
	DiningTableRow selectByToken(@Param("tableToken") String tableToken);

	/** テーブルトークンで論理削除されていないテーブルの行をロックし、ID を返す。無ければ null */
	Long selectIdByTokenForUpdate(@Param("tableToken") String tableToken);

	/** テーブルを追加する。採番した ID を param.tableId に設定する。同名があれば DuplicateKeyException */
	int insert(DiningTableInsertParam param);

	/** テーブル名を更新する。対象が無ければ 0 を返す。同名があれば DuplicateKeyException */
	int updateName(@Param("tableId") long tableId, @Param("name") String name);

	/** テーブルトークンを更新する。対象が無ければ 0 を返す */
	int updateToken(@Param("tableId") long tableId, @Param("tableToken") String tableToken);

	/** 論理削除されていないテーブルの行をロックし、ID を返す。無ければ null */
	Long selectIdForUpdate(@Param("tableId") long tableId);

	/** テーブルに OPEN の利用セッションがあるか */
	boolean existsOpenSession(@Param("tableId") long tableId);

	/** テーブルを論理削除する */
	int delete(@Param("tableId") long tableId);
}
