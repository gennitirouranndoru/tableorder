package com.mikazuki.tableorder.dashboard;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DashboardMapper {

	/** 論理削除していないテーブルの状況。tableId が null なら全テーブル。テーブル名の昇順 */
	List<DashboardTableRow> selectTables(@Param("tableId") Long tableId);

	/** 直近の呼び出し。新しい順に limit 件まで */
	List<RecentCallRow> selectRecentCalls(@Param("limit") int limit);
}
