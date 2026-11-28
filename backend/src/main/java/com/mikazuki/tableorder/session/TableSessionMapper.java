package com.mikazuki.tableorder.session;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TableSessionMapper {

	/** 利用セッションの行をロックして取得する（技術設計書 5.5）。無ければ null */
	TableSession selectByIdForUpdate(@Param("sessionId") long sessionId);
}
